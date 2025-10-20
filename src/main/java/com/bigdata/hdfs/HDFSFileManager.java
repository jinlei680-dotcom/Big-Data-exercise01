package com.bigdata.hdfs;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.*;
import org.apache.hadoop.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * HDFS 文件管理器
 * 提供基本的 HDFS 文件操作功能
 */
public class HDFSFileManager implements AutoCloseable {
    private static final Logger logger = LoggerFactory.getLogger(HDFSFileManager.class);

    /**
     * Hadoop 的文件系统客户端，负责与 NameNode/DataNode 交互。
     */
    private FileSystem fileSystem;
    /**
     * Hadoop 配置对象，承载如 `fs.defaultFS` 等客户端配置项。
     */
    private Configuration configuration;
    private boolean closeOnExit = true;

    /**
     * 构造函数，初始化 HDFS 连接
     * @param hdfsUri HDFS 的 URI，例如 "hdfs://localhost:9000"
     */
    public HDFSFileManager(String hdfsUri) throws IOException {
        this(hdfsUri, null);
    }

    /**
     * 构造函数（带用户），使用指定用户身份连接 HDFS。
     * 说明：当集群未启用 Kerberos 时，可通过此方式以任意用户名访问；
     * 若启用 Kerberos，本方法的用户参数不会改变认证身份。
     * @param hdfsUri HDFS 的 URI，例如 "hdfs://host:8020"
     * @param hdfsUser 希望以该用户名访问（如 "hadoop"、"student"）
     */
    public HDFSFileManager(String hdfsUri, String hdfsUser) throws IOException {
        try {
            this.configuration = new Configuration();
            if (hdfsUri != null && !hdfsUri.trim().isEmpty()) {
                configuration.set("fs.defaultFS", hdfsUri.trim());
            }
            if (hdfsUser != null && !hdfsUser.trim().isEmpty()) {
                this.fileSystem = FileSystem.get(new URI(hdfsUri), configuration, hdfsUser.trim());
                logger.info("已连接到 HDFS: {} 以用户 {}", hdfsUri, hdfsUser.trim());
            } else {
                this.fileSystem = FileSystem.get(new URI(hdfsUri), configuration);
                logger.info("已连接到 HDFS: {}", hdfsUri);
            }
        } catch (Exception e) {
            throw new IOException("初始化 HDFS 连接失败: " + hdfsUri, e);
        }
    }

    /**
     * 使用已有 FileSystem 复用连接的构造函数。
     * 适合与持久连接服务配合使用，避免重复建立连接。
     */
    public HDFSFileManager(FileSystem fs) {
        this.fileSystem = fs;
        this.closeOnExit = false;
        Configuration conf = null;
        try { conf = fs.getConf(); } catch (Exception ignored) {}
        this.configuration = (conf != null) ? conf : new Configuration();
        try {
            logger.info("复用已有 HDFS 连接: {}", (fs != null ? fs.getUri() : "null"));
        } catch (Exception e) {
            logger.info("复用已有 HDFS 连接");
        }
    }

    /**
     * 上传本地文件到 HDFS
     * @param localPath 本地文件路径
     * @param hdfsPath HDFS 目标路径
     * @param overwrite 是否覆盖已存在的文件
     * @return 上传是否成功
     */
    public boolean uploadFile(String localPath, String hdfsPath, boolean overwrite) {
        long start = System.currentTimeMillis();
        try {
            File localFile = new File(localPath);
            if (!localFile.exists() || !localFile.isFile()) {
                logger.error("本地文件不存在或不是文件: {}", localPath);
                return false;
            }

            Path dst = new Path(hdfsPath);
            Path parent = dst.getParent();
            if (parent != null && !fileSystem.exists(parent)) {
                boolean mkOk = fileSystem.mkdirs(parent);
                logger.info("创建 HDFS 目录 {}: {}", parent, mkOk);
            }

            fileSystem.copyFromLocalFile(false, overwrite, new Path(localPath), dst);
            long elapsed = System.currentTimeMillis() - start;
            logger.info("上传完成: {} -> {}, overwrite={}, size={} bytes, 耗时={}ms",
                    localPath, hdfsPath, overwrite, localFile.length(), elapsed);
            return true;
        } catch (Exception e) {
            logger.error("上传失败: {} -> {}", localPath, hdfsPath, e);
            return false;
        }
    }

    /**
     * 从 HDFS 下载文件到本地
     * @param hdfsPath HDFS 文件路径
     * @param localPath 本地目标路径
     * @param overwrite 是否覆盖已存在的文件
     * @return 下载是否成功
     */
    public boolean downloadFile(String hdfsPath, String localPath, boolean overwrite) {
        long start = System.currentTimeMillis();
        try {
            Path src = new Path(hdfsPath);
            if (!fileSystem.exists(src)) {
                logger.error("HDFS 文件不存在: {}", hdfsPath);
                return false;
            }

            java.nio.file.Path local = Paths.get(localPath);
            if (Files.exists(local)) {
                if (!overwrite) {
                    logger.warn("本地文件已存在且不覆盖: {}", localPath);
                    return false;
                }
                Files.delete(local);
            }
            // 确保父目录存在
            if (local.getParent() != null && !Files.exists(local.getParent())) {
                Files.createDirectories(local.getParent());
            }

            // 使用原生方式避免本地文件系统额外包装
            fileSystem.copyToLocalFile(false, src, new Path(local.toString()), true);
            long elapsed = System.currentTimeMillis() - start;
            logger.info("下载完成: {} -> {}, 耗时={}ms", hdfsPath, localPath, elapsed);
            return true;
        } catch (Exception e) {
            logger.error("下载失败: {} -> {}", hdfsPath, localPath, e);
            return false;
        }
    }

    /**
     * 删除 HDFS 中的文件或目录
     * @param hdfsPath HDFS 路径
     * @param recursive 是否递归删除（用于目录）
     * @return 删除是否成功
     */
    public boolean deleteFile(String hdfsPath, boolean recursive) {
        try {
            Path path = new Path(hdfsPath);
            if (!fileSystem.exists(path)) {
                logger.warn("删除目标不存在: {}", hdfsPath);
                return false;
            }
            boolean ok = fileSystem.delete(path, recursive);
            logger.info("删除 {} (recursive={}): {}", hdfsPath, recursive, ok);
            return ok;
        } catch (Exception e) {
            logger.error("删除失败: {}", hdfsPath, e);
            return false;
        }
    }

    /**
     * 递归列出目录中的所有文件和子目录
     * @param hdfsPath HDFS 目录路径
     * @param depth 当前递归深度（用于格式化输出）
     */
    public void listDirectory(String hdfsPath, int depth) {
        try {
            Path path = new Path(hdfsPath);
            if (!fileSystem.exists(path)) {
                logger.warn("路径不存在: {}", hdfsPath);
                return;
            }
            listDirectoryInternal(path, depth);
        } catch (Exception e) {
            logger.error("遍历目录失败: {}", hdfsPath, e);
        }
    }

    private void listDirectoryInternal(Path path, int depth) throws IOException {
        FileStatus status = fileSystem.getFileStatus(path);
        String indent = repeat("  ", depth);
        logger.info("{}{} {}", indent, status.isDirectory() ? "[D]" : "[F]", status.getPath());
        if (status.isDirectory()) {
            FileStatus[] list = fileSystem.listStatus(path);
            if (list == null) return;
            for (FileStatus s : list) {
                listDirectoryInternal(s.getPath(), depth + 1);
            }
        }
    }

    /**
     * 将目录树以字符串形式返回（辅助 Web 展示）
     */
    public String listDirectoryAsString(String hdfsPath) {
        StringBuilder sb = new StringBuilder();
        try {
            Path path = new Path(hdfsPath);
            if (!fileSystem.exists(path)) {
                return "路径不存在: " + hdfsPath;
            }
            buildDirectoryString(path, 0, sb);
        } catch (Exception e) {
            sb.append("遍历目录失败: ").append(e.getMessage());
        }
        return sb.toString();
    }

    private void buildDirectoryString(Path path, int depth, StringBuilder sb) throws IOException {
        FileStatus status = fileSystem.getFileStatus(path);
        sb.append(repeat("  ", depth))
          .append(status.isDirectory() ? "[D] " : "[F] ")
          .append(status.getPath())
          .append('\n');
        if (status.isDirectory()) {
            FileStatus[] list = fileSystem.listStatus(path);
            if (list == null) return;
            for (FileStatus s : list) {
                buildDirectoryString(s.getPath(), depth + 1, sb);
            }
        }
    }

    /**
     * 统计目录信息
     * @param hdfsPath HDFS 目录路径
     * @return DirectoryStats 对象，包含统计信息
     */
    public DirectoryStats getDirectoryStats(String hdfsPath) {
        DirectoryStats stats = new DirectoryStats(0, 0, 0);
        try {
            Path path = new Path(hdfsPath);
            if (!fileSystem.exists(path)) {
                logger.warn("路径不存在: {}", hdfsPath);
                return stats;
            }
            accumulateStats(path, stats);
        } catch (Exception e) {
            logger.error("统计目录失败: {}", hdfsPath, e);
        }
        return stats;
    }

    private void accumulateStats(Path path, DirectoryStats stats) throws IOException {
        FileStatus status = fileSystem.getFileStatus(path);
        if (status.isDirectory()) {
            stats.directoryCount++;
            FileStatus[] list = fileSystem.listStatus(path);
            if (list == null) return;
            for (FileStatus s : list) {
                accumulateStats(s.getPath(), stats);
            }
        } else {
            stats.fileCount++;
            stats.totalSize += status.getLen(); // 逻辑大小，不考虑副本数
        }
    }

    /**
     * 将 HDFS 文件内容写到输出流（用于 Web 下载）
     */
    public boolean downloadToStream(String hdfsPath, OutputStream out) {
        FSDataInputStream in = null;
        try {
            Path src = new Path(hdfsPath);
            if (!fileSystem.exists(src)) {
                logger.warn("HDFS 文件不存在: {}", hdfsPath);
                return false;
            }
            in = fileSystem.open(src);
            IOUtils.copyBytes(in, out, configuration, false);
            return true;
        } catch (Exception e) {
            logger.error("下载到流失败: {}", hdfsPath, e);
            return false;
        } finally {
            IOUtils.closeStream(in);
        }
    }

    /**
     * 关闭 HDFS 连接
     */
    @Override
    public void close() {
        if (fileSystem != null && closeOnExit) {
            try {
                fileSystem.close();
                logger.info("已关闭 HDFS 连接");
            } catch (IOException e) {
                logger.warn("关闭 HDFS 连接时出错", e);
            }
        }
    }

    /**
     * 目录统计信息类
     */
    /**
     * 目录统计信息
     * - fileCount：文件个数
     * - directoryCount：目录个数
     * - totalSize：逻辑大小（不含副本系数）
     */
    public static class DirectoryStats {
        private long fileCount;
        private long directoryCount;
        private long totalSize;

        public DirectoryStats(long fileCount, long directoryCount, long totalSize) {
            this.fileCount = fileCount;
            this.directoryCount = directoryCount;
            this.totalSize = totalSize;
        }

        public long getFileCount() {
            return fileCount;
        }

        public long getDirectoryCount() {
            return directoryCount;
        }

        public long getTotalSize() {
            return totalSize;
        }

        @Override
        public String toString() {
            return "DirectoryStats{" +
                    "fileCount=" + fileCount +
                    ", directoryCount=" + directoryCount +
                    ", totalSize=" + totalSize +
                    '}';
        }
    }

    private static String repeat(String s, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) sb.append(s);
        return sb.toString();
    }

    /**
     * 主方法，用于测试 HDFS 文件管理器
     */
    public static void main(String[] args) {
        HDFSFileManager manager = null;
        try {
            // 1. 创建 HDFSFileManager 实例（可通过系统属性 hdfs.uri 指定）
            String uri = System.getProperty("hdfs.uri", "hdfs://localhost:9000");
            manager = new HDFSFileManager(uri);

            // 2. 测试文件上传功能（请确保本地存在该文件）
            String local = "./sample.txt";
            String dst = "/tmp/hdfs-file-manager/sample.txt";
            if (new File(local).exists()) {
                manager.uploadFile(local, dst, true);
            } else {
                logger.warn("本地示例文件不存在，跳过上传测试: {}", local);
            }

            // 3. 测试目录遍历功能
            manager.listDirectory("/tmp/hdfs-file-manager", 0);

            // 4. 测试文件下载功能
            manager.downloadFile(dst, "./downloaded-sample.txt", true);

            // 5. 测试目录统计功能
            DirectoryStats stats = manager.getDirectoryStats("/tmp/hdfs-file-manager");
            logger.info("目录统计: {}", stats);

            // 6. 测试文件删除功能
            manager.deleteFile(dst, false);
        } catch (Exception e) {
            logger.error("程序执行出错", e);
        } finally {
            if (manager != null) {
                manager.close();
            }
        }
    }
}