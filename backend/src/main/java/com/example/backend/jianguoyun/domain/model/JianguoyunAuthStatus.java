package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;

/** 坚果云认证与配置只读状态视图（隐藏应用密码明文，可安全返回给前端）。 */
public record JianguoyunAuthStatus(
        boolean connected,
        String serverUrl,
        String username,
        boolean hasAppPassword,
        String basePath,
        Instant lastVerifiedAt,
        Instant updatedAt
) {
    /** 构造尚未配置坚果云连接时的默认状态视图。 */
    public static JianguoyunAuthStatus disconnected() {
        return new JianguoyunAuthStatus(
                false,
                JianguoyunCredential.DEFAULT_SERVER_URL,
                "",
                false,
                JianguoyunCredential.DEFAULT_BASE_PATH,
                null,
                null
        );
    }
}