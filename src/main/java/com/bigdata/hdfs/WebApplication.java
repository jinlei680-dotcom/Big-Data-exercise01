package com.bigdata.hdfs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 应用入口类。
 * 说明：使用 Spring Boot 自带的嵌入式 Tomcat 在端口 8080 启动 Web 服务。
 */
@SpringBootApplication
public class WebApplication {
    /**
     * 启动方法，加载 Spring 上下文并开启 Web 服务。
     */
    public static void main(String[] args) {
        SpringApplication.run(WebApplication.class, args);
    }
}