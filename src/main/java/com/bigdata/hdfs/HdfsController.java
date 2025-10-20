package com.bigdata.hdfs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;

/**
 * HDFS REST 控制器
 * 提供上传、下载、列表、统计、删除等接口。
 * 默认使用配置项 `hdfs.uri` 与 `hdfs.user` 建立连接。
 */
@RestController
@RequestMapping("/api/hdfs")
public class HdfsController {

    /**
     * 默认 HDFS URI（可由 application.yml 的 hdfs.uri 覆盖），
     * 也可通过请求参数 hdfsUri 临时覆盖。
     */
    @Value("${hdfs.uri:hdfs://localhost:9000}")
    private String defaultHdfsUri;

    /**
     * 默认 HDFS 用户（application.yml 的 hdfs.user），
     * 控制器在创建连接时传入该用户身份；若集群启用 Kerberos，此设置不生效。
     */
    @Value("${hdfs.user:hadoop}")
    private String defaultHdfsUser;

    /**
     * 选择本次请求使用的 HDFS URI。
     * 优先使用请求参数传入的值，否则回落到默认配置。
     */
    private String useUri(String override) {
        return (override != null && !override.trim().isEmpty()) ? override.trim() : defaultHdfsUri;
    }

    /**
     * 上传文件到 HDFS
     * 参数：
     * - file：本地上传的文件内容（multipart）
     * - hdfsPath：目标路径，必须包含文件名
     * - overwrite：是否覆盖已存在文件
     * - hdfsUri：可选，用于覆盖默认连接的 HDFS URI
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file,
                                      @RequestParam("hdfsPath") String hdfsPath,
                                      @RequestParam(value = "overwrite", defaultValue = "false") boolean overwrite,
                                      @RequestParam(value = "hdfsUri", required = false) String hdfsUri) {
        Map<String, Object> resp = new HashMap<>();
        Path temp = null;
        try (HDFSFileManager manager = createManager(hdfsUri)) {
            temp = Files.createTempFile("upload-", "-" + file.getOriginalFilename());
            file.transferTo(temp.toFile());
            boolean ok = manager.uploadFile(temp.toString(), hdfsPath, overwrite);
            resp.put("success", ok);
            resp.put("message", ok ? "上传成功" : "上传失败");
            return resp;
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage());
            return resp;
        } finally {
            try { if (temp != null) Files.deleteIfExists(temp); } catch (Exception ignored) {}
        }
    }

    /**
     * 从 HDFS 下载文件并以流方式响应浏览器。
     * 参数：
     * - hdfsPath：要下载的 HDFS 文件路径
     * - hdfsUri：可选，覆盖默认 HDFS URI
     */
    @GetMapping(value = "/download")
    public ResponseEntity<StreamingResponseBody> download(@RequestParam("hdfsPath") String hdfsPath,
                                                          @RequestParam(value = "hdfsUri", required = false) String hdfsUri) {
        String filename = hdfsPath;
        int idx = hdfsPath.lastIndexOf('/');
        if (idx >= 0 && idx < hdfsPath.length() - 1) {
            filename = hdfsPath.substring(idx + 1);
        }
        String uri = useUri(hdfsUri);

        StreamingResponseBody body = outputStream -> {
            try (HDFSFileManager manager = createManager(uri)) {
                manager.downloadToStream(hdfsPath, outputStream);
            }
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }

    /**
     * 删除 HDFS 中的文件或目录。
     * 参数：
     * - hdfsPath：目标路径
     * - recursive：删除目录时是否递归
     * - hdfsUri：可选，覆盖默认 HDFS URI
     */
    @DeleteMapping("/delete")
    public Map<String, Object> delete(@RequestParam("hdfsPath") String hdfsPath,
                                      @RequestParam(value = "recursive", defaultValue = "false") boolean recursive,
                                      @RequestParam(value = "hdfsUri", required = false) String hdfsUri) {
        Map<String, Object> resp = new HashMap<>();
        try (HDFSFileManager manager = createManager(hdfsUri)) {
            boolean ok = manager.deleteFile(hdfsPath, recursive);
            resp.put("success", ok);
            resp.put("message", ok ? "删除成功" : "删除失败或路径不存在");
            return resp;
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage());
            return resp;
        }
    }

    /**
     * 列出目录内容（树形文本）。
     * 参数：
     * - hdfsPath：目录路径
     * - hdfsUri：可选，覆盖默认 HDFS URI
     */
    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam("hdfsPath") String hdfsPath,
                                    @RequestParam(value = "hdfsUri", required = false) String hdfsUri) {
        Map<String, Object> resp = new HashMap<>();
        try (HDFSFileManager manager = createManager(hdfsUri)) {
            String text = manager.listDirectoryAsString(hdfsPath);
            resp.put("success", true);
            resp.put("content", text);
            return resp;
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage());
            return resp;
        }
    }

    /**
     * 目录统计信息：文件数、目录数、总大小（逻辑大小，不含副本系数）。
     * 参数：
     * - hdfsPath：目录路径
     * - hdfsUri：可选，覆盖默认 HDFS URI
     * 返回：fileCount / directoryCount / totalSize（带单位）/ totalSizeBytes（字节数）
     */
    @GetMapping("/stats")
    public Map<String, Object> stats(@RequestParam("hdfsPath") String hdfsPath,
                                     @RequestParam(value = "hdfsUri", required = false) String hdfsUri) {
        Map<String, Object> resp = new HashMap<>();
        try (HDFSFileManager manager = createManager(hdfsUri)) {
            HDFSFileManager.DirectoryStats s = manager.getDirectoryStats(hdfsPath);
            resp.put("success", true);
            resp.put("fileCount", s.getFileCount());
            resp.put("directoryCount", s.getDirectoryCount());
            resp.put("totalSize", formatBytes(s.getTotalSize()));
            resp.put("totalSizeBytes", s.getTotalSize());
            return resp;
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", e.getMessage());
            return resp;
        }
    }

    @Autowired
    private HdfsConnectionService connectionService;

    private HDFSFileManager createManager(String hdfsUri) throws java.io.IOException {
        if (connectionService != null && connectionService.isConnected()) {
            return new HDFSFileManager(connectionService.getFileSystem());
        }
        return new HDFSFileManager(useUri(hdfsUri), defaultHdfsUser);
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return connectionService.status();
    }

    @PostMapping("/connect")
    public Map<String, Object> connect(@RequestParam(value = "hdfsUri", required = false) String hdfsUri,
                                       @RequestParam(value = "hdfsUser", required = false) String hdfsUser) {
        String uri = useUri(hdfsUri);
        String user = (hdfsUser != null && !hdfsUser.trim().isEmpty()) ? hdfsUser.trim() : defaultHdfsUser;
        return connectionService.connect(uri, user);
    }

    @PostMapping("/disconnect")
    public Map<String, Object> disconnect() {
        return connectionService.disconnect();
    }

    private String formatBytes(long bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB", "PB"};
        if (bytes < 1024) return bytes + " " + units[0];
        double value = bytes;
        int idx = 0;
        while (value >= 1024 && idx < units.length - 1) {
            value /= 1024;
            idx++;
        }
        return String.format(Locale.ROOT, "%.2f %s", value, units[idx]);
    }
}