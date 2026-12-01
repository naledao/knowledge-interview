package com.example.backend.jianguoyun.application.dto;

/** 保存或测试坚果云 WebDAV 连接配置的命令对象。 */
public record SaveJianguoyunConfigCommand(
        String serverUrl,
        String username,
        String appPassword,
        String basePath
) {
}