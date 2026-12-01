package com.example.backend.jianguoyun.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 坚果云 WebDAV 外部配置属性。
 * 落盘加密密钥与请求超时可通过环境变量注入。
 */
@Component
@ConfigurationProperties(prefix = "jianguoyun.webdav")
public class JianguoyunProperties {
    /** 第三方应用密码落盘可选加密密钥；配置后使用 AES-256-GCM 加密存储。 */
    private String encryptionKey = "";
    /** 连接超时时间（秒），默认 10 秒。 */
    private long connectTimeoutSeconds = 10;
    /** 单次 WebDAV 常规请求超时时间（秒），默认 20 秒。 */
    private long requestTimeoutSeconds = 20;
    /** 单次 WebDAV 文件上传超时时间（秒），默认 60 秒。 */
    private long uploadTimeoutSeconds = 60;

    public String getEncryptionKey() { return encryptionKey; }
    public void setEncryptionKey(String encryptionKey) { this.encryptionKey = encryptionKey == null ? "" : encryptionKey.trim(); }

    public long getConnectTimeoutSeconds() { return connectTimeoutSeconds; }
    public void setConnectTimeoutSeconds(long connectTimeoutSeconds) { this.connectTimeoutSeconds = connectTimeoutSeconds; }

    public long getRequestTimeoutSeconds() { return requestTimeoutSeconds; }
    public void setRequestTimeoutSeconds(long requestTimeoutSeconds) { this.requestTimeoutSeconds = requestTimeoutSeconds; }

    public long getUploadTimeoutSeconds() { return uploadTimeoutSeconds; }
    public void setUploadTimeoutSeconds(long uploadTimeoutSeconds) { this.uploadTimeoutSeconds = uploadTimeoutSeconds; }

    /** 返回合法的连接超时时间。 */
    public Duration connectTimeout() {
        return Duration.ofSeconds(connectTimeoutSeconds > 0 ? connectTimeoutSeconds : 10);
    }

    /** 返回合法的常规请求超时时间。 */
    public Duration requestTimeout() {
        return Duration.ofSeconds(requestTimeoutSeconds > 0 ? requestTimeoutSeconds : 20);
    }

    /** 返回合法的文件上传超时时间。 */
    public Duration uploadTimeout() {
        return Duration.ofSeconds(uploadTimeoutSeconds > 0 ? uploadTimeoutSeconds : 60);
    }
}