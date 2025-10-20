package com.bigdata.hdfs;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;

/**
 * HDFS 连接管理服务
 * - 提供建立/关闭持久连接的方法
 * - 其他接口可复用该连接，避免频繁创建 FileSystem
 */
@Service
public class HdfsConnectionService {
    private static final Logger logger = LoggerFactory.getLogger(HdfsConnectionService.class);

    private volatile FileSystem activeFs;
    private volatile String activeUri;
    private volatile String activeUser;

    /**
     * 建立 HDFS 连接。如果已有连接，会先关闭旧连接。
     * @param hdfsUri 目标 HDFS URI
     * @param hdfsUser 访问用户（可选，Kerberos 环境下可能不生效）
     * @return 结果信息：success/ message/ uri/ user
     */
    public synchronized Map<String, Object> connect(String hdfsUri, String hdfsUser) {
        Map<String, Object> resp = new HashMap<>();
        try {
            // 关闭旧连接
            if (activeFs != null) {
                try { activeFs.close(); } catch (Exception ignored) {}
                activeFs = null; activeUri = null; activeUser = null;
            }

            Configuration conf = new Configuration();
            if (hdfsUri != null && !hdfsUri.trim().isEmpty()) {
                conf.set("fs.defaultFS", hdfsUri.trim());
            }

            if (hdfsUser != null && !hdfsUser.trim().isEmpty()) {
                activeFs = FileSystem.get(new URI(hdfsUri), conf, hdfsUser.trim());
                activeUser = hdfsUser.trim();
            } else {
                activeFs = FileSystem.get(new URI(hdfsUri), conf);
                activeUser = null;
            }
            activeUri = hdfsUri;
            logger.info("已建立持久 HDFS 连接: {} user={}", activeUri, activeUser);
            resp.put("success", true);
            resp.put("message", "连接成功");
            resp.put("uri", activeUri);
            resp.put("user", activeUser);
            return resp;
        } catch (Exception e) {
            logger.error("建立 HDFS 连接失败: {}", hdfsUri, e);
            resp.put("success", false);
            resp.put("message", e.getMessage());
            resp.put("uri", hdfsUri);
            resp.put("user", hdfsUser);
            return resp;
        }
    }

    /**
     * 关闭当前 HDFS 连接
     */
    public synchronized Map<String, Object> disconnect() {
        Map<String, Object> resp = new HashMap<>();
        if (activeFs != null) {
            try { activeFs.close(); } catch (IOException ignored) {}
            logger.info("已关闭持久 HDFS 连接");
            activeFs = null; activeUri = null; activeUser = null;
            resp.put("success", true);
            resp.put("message", "连接已关闭");
        } else {
            resp.put("success", true);
            resp.put("message", "当前无活动连接");
        }
        resp.put("connected", false);
        return resp;
    }

    /**
     * 当前连接状态
     */
    public synchronized Map<String, Object> status() {
        Map<String, Object> resp = new HashMap<>();
        resp.put("connected", activeFs != null);
        resp.put("uri", activeUri);
        resp.put("user", activeUser);
        return resp;
    }

    /**
     * 是否已连接
     */
    public boolean isConnected() { return activeFs != null; }

    /**
     * 获取当前连接的 FileSystem
     */
    public FileSystem getFileSystem() { return activeFs; }
}