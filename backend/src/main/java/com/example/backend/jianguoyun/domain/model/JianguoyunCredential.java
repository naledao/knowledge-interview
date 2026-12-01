package com.example.backend.jianguoyun.domain.model;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;

/**
 * 坚果云 WebDAV 连接凭据值对象。
 * 封装服务器地址、账号邮箱、第三方应用密码与目标工作目录的规范化及 Basic Auth 生成。
 */
public record JianguoyunCredential(
        String serverUrl,
        String username,
        String appPassword,
        String basePath
) {
    /** 坚果云官方默认 WebDAV 服务器地址。 */
    public static final String DEFAULT_SERVER_URL = "https://dav.jianguoyun.com/dav/";
    /** 默认同步工作目录（位于「我的坚果云」下）。 */
    public static final String DEFAULT_BASE_PATH = "/我的坚果云/knowledge-interview";

    public JianguoyunCredential {
        serverUrl = normalizeServerUrl(serverUrl);
        username = trimToEmpty(username);
        appPassword = trimToEmpty(appPassword);
        basePath = normalizeBasePath(basePath);
        if (username.isBlank()) {
            throw new JianguoyunAuthException(JianguoyunAuthException.ErrorCode.INVALID_CONFIG, "坚果云账号邮箱不能为空");
        }
        if (appPassword.isBlank()) {
            throw new JianguoyunAuthException(JianguoyunAuthException.ErrorCode.INVALID_CONFIG, "第三方应用密码不能为空");
        }
    }

    /** 构造标准 HTTP Basic 认证请求头值。 */
    public String basicAuthorizationHeader() {
        String raw = username + ":" + appPassword;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 计算目标工作目录在 WebDAV 上的完整请求地址（以斜杠结尾）。 */
    public String targetDirectoryUrl() {
        String root = serverUrl.endsWith("/") ? serverUrl.substring(0, serverUrl.length() - 1) : serverUrl;
        if ("/".equals(basePath)) {
            return root + "/";
        }
        return root + encodePathSegments(basePath) + "/";
    }

    /** 规范化并校验 WebDAV 服务器地址，确保以斜杠结尾。 */
    public static String normalizeServerUrl(String rawUrl) {
        String candidate = trimToEmpty(rawUrl);
        if (candidate.isEmpty()) {
            candidate = DEFAULT_SERVER_URL;
        }
        URI uri;
        try {
            uri = URI.create(candidate);
        } catch (IllegalArgumentException ex) {
            throw new JianguoyunAuthException(JianguoyunAuthException.ErrorCode.INVALID_CONFIG, "WebDAV 服务器地址格式无效", ex);
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) || uri.getHost() == null) {
            throw new JianguoyunAuthException(JianguoyunAuthException.ErrorCode.INVALID_CONFIG, "WebDAV 服务器地址必须以 http:// 或 https:// 开头");
        }
        return candidate.endsWith("/") ? candidate : candidate + "/";
    }

    /** 规范化工作目录路径，统一为以单斜杠开头且不带末尾斜杠的格式。 */
    public static String normalizeBasePath(String rawPath) {
        String cleaned = trimToEmpty(rawPath).replace('\\', '/');
        if (cleaned.isEmpty() || "/".equals(cleaned)) {
            return DEFAULT_BASE_PATH;
        }
        StringBuilder sb = new StringBuilder();
        for (String segment : cleaned.split("/")) {
            String trimmed = segment.trim();
            if (trimmed.isEmpty() || ".".equals(trimmed)) {
                continue;
            }
            if ("..".equals(trimmed)) {
                throw new JianguoyunAuthException(JianguoyunAuthException.ErrorCode.INVALID_CONFIG, "同步目录不能包含上级路径 '..'");
            }
            sb.append('/').append(trimmed);
        }
        return sb.length() == 0 ? DEFAULT_BASE_PATH : sb.toString();
    }

    /** 对多级目录中的中文或空格段进行 URL 编码，供 HttpClient 请求使用。 */
    public static String encodePathSegments(String normalizedPath) {
        if (normalizedPath == null || normalizedPath.isEmpty() || "/".equals(normalizedPath)) {
            return "";
        }
        StringBuilder encoded = new StringBuilder();
        for (String segment : normalizedPath.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            encoded.append('/').append(java.net.URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return encoded.toString();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}