-- 坚果云 WebDAV 认证配置表：持久化账号邮箱、加密后的第三方应用密码与同步工作目录
CREATE TABLE IF NOT EXISTS jianguoyun_auth_config (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    config_key VARCHAR(64) NOT NULL COMMENT '配置标识，单用户默认 default',
    server_url VARCHAR(255) NOT NULL DEFAULT 'https://dav.jianguoyun.com/dav/' COMMENT '坚果云 WebDAV 服务器地址',
    username VARCHAR(255) NOT NULL COMMENT '坚果云账号邮箱',
    app_password TEXT NOT NULL COMMENT '第三方应用密码（配置加密密钥时为 AES-GCM 密文）',
    base_path VARCHAR(255) NOT NULL DEFAULT '/我的坚果云/knowledge-interview' COMMENT '知识库同步工作目录',
    last_verified_at DATETIME NULL COMMENT '最近一次连通性校验通过时间（UTC）',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次保存时间（UTC）',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间（UTC）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_jianguoyun_config_key (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='坚果云 WebDAV 认证配置表';