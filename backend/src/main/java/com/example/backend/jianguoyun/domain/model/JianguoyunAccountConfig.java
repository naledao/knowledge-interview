package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * 坚果云 WebDAV 账号配置聚合根。
 * 维护单用户默认账号的连接凭据与最近校验时间。
 */
public class JianguoyunAccountConfig {
    /** 单用户个人知识库默认配置键。 */
    public static final String DEFAULT_CONFIG_KEY = "default";

    private final String configKey;
    private final JianguoyunCredential credential;
    private final Instant lastVerifiedAt;
    private final Instant createdAt;
    private final Instant updatedAt;

    public JianguoyunAccountConfig(
            String configKey,
            JianguoyunCredential credential,
            Instant lastVerifiedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.configKey = (configKey == null || configKey.isBlank()) ? DEFAULT_CONFIG_KEY : configKey.trim();
        this.credential = Objects.requireNonNull(credential, "credential 不能为空");
        this.lastVerifiedAt = lastVerifiedAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt 不能为空");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt 不能为空");
    }

    /** 创建或覆盖更新默认账号配置。 */
    public static JianguoyunAccountConfig createOrUpdate(
            JianguoyunAccountConfig existing,
            JianguoyunCredential credential,
            Instant verifiedAt,
            Instant now
    ) {
        Instant created = existing != null ? existing.createdAt() : now;
        return new JianguoyunAccountConfig(DEFAULT_CONFIG_KEY, credential, verifiedAt, created, now);
    }

    /** 转换为对外展示的安全状态视图（不暴露应用密码明文）。 */
    public JianguoyunAuthStatus toStatusView() {
        return new JianguoyunAuthStatus(
                true,
                credential.serverUrl(),
                credential.username(),
                !credential.appPassword().isBlank(),
                credential.basePath(),
                lastVerifiedAt,
                updatedAt
        );
    }

    public String configKey() { return configKey; }
    public JianguoyunCredential credential() { return credential; }
    public Instant lastVerifiedAt() { return lastVerifiedAt; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}