package com.example.backend.jianguoyun.infrastructure.webdav;

import com.example.backend.jianguoyun.domain.gateway.JianguoyunWebDavGateway;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadFile;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;
import com.example.backend.jianguoyun.infrastructure.config.JianguoyunProperties;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * 基于 JDK 17 原生 HttpClient 的坚果云 WebDAV 网关实现。
 * 使用 PROPFIND 校验 Basic Auth 认证并列举目录，使用 MKCOL 逐级创建目录，使用 PUT 上传文件。
 */
@Component
public class HttpClientJianguoyunWebDavGateway implements JianguoyunWebDavGateway {
    private static final String PROPFIND_BODY = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
            + "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:displayname/><d:resourcetype/></d:prop></d:propfind>";

    private final HttpClient httpClient;
    private final Duration requestTimeout;
    private final Duration uploadTimeout;

    @Autowired
    public HttpClientJianguoyunWebDavGateway(JianguoyunProperties properties) {
        this(
                HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build(),
                properties.requestTimeout(),
                properties.uploadTimeout()
        );
    }

    /** 供单元测试注入自定义超时与 HttpClient 的构造器。 */
    HttpClientJianguoyunWebDavGateway(HttpClient httpClient, Duration requestTimeout) {
        this(httpClient, requestTimeout, requestTimeout);
    }

    /** 供单元测试分别指定常规请求超时与上传超时的构造器。 */
    HttpClientJianguoyunWebDavGateway(HttpClient httpClient, Duration requestTimeout, Duration uploadTimeout) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient 不能为空");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout 不能为空");
        this.uploadTimeout = Objects.requireNonNull(uploadTimeout, "uploadTimeout 不能为空");
    }

    @Override
    public JianguoyunConnectionCheckResult verifyAndPrepare(JianguoyunCredential credential, boolean ensureBasePath) {
        HttpResponse<String> rootResp = sendPropfind(credential.serverUrl(), credential.basicAuthorizationHeader(), "1");
        validateRootStatus(rootResp.statusCode());
        List<String> rootEntries = parseDisplayNames(rootResp.body());

        if (!ensureBasePath) {
            boolean exists = resourceExists(credential.targetDirectoryUrl(), credential.basicAuthorizationHeader());
            String msg = exists
                    ? "WebDAV 认证成功，工作目录已就绪。"
                    : "WebDAV 认证成功（工作目录将在保存连接时自动创建）。";
            return new JianguoyunConnectionCheckResult(true, rootResp.statusCode(), exists, false, rootEntries, msg);
        }

        boolean created = ensureDirectoryHierarchy(credential, credential.basePath());
        String msg = created
                ? "WebDAV 认证成功，并已自动创建工作目录：" + credential.basePath()
                : "WebDAV 认证成功，工作目录已就绪：" + credential.basePath();
        return new JianguoyunConnectionCheckResult(true, rootResp.statusCode(), true, created, rootEntries, msg);
    }

    @Override
    public JianguoyunUploadResult uploadFile(JianguoyunCredential credential, JianguoyunUploadFile file) {
        Objects.requireNonNull(credential, "credential 不能为空");
        Objects.requireNonNull(file, "file 不能为空");

        String authHeader = credential.basicAuthorizationHeader();
        // 先确保目标父目录（含基础工作目录与相对子目录）逐级存在
        ensureDirectoryHierarchy(credential, file.resolveRemoteDirectory(credential));

        String remotePath = file.resolveRemotePath(credential);
        String remoteUrl = file.resolveRemoteUrl(credential);

        // 若调用方关闭覆盖模式，则先探测目标文件是否已存在
        if (!file.overwrite() && resourceExists(remoteUrl, authHeader)) {
            throw new JianguoyunAuthException(ErrorCode.FILE_ALREADY_EXISTS,
                    "坚果云目标文件已存在，未开启覆盖模式：" + remotePath);
        }

        HttpRequest putRequest = HttpRequest.newBuilder()
                .uri(URI.create(remoteUrl))
                .timeout(uploadTimeout)
                .header("Authorization", authHeader)
                .header("Content-Type", file.contentType())
                .PUT(HttpRequest.BodyPublishers.ofByteArray(file.content()))
                .build();

        HttpResponse<String> resp = execute(putRequest, "上传文件到坚果云失败");
        int statusCode = resp.statusCode();
        validateUploadStatus(statusCode);

        String etag = resp.headers().firstValue("ETag").orElse("");
        boolean created = statusCode == 201;
        return new JianguoyunUploadResult(
                remotePath,
                file.relativePath(),
                remoteUrl,
                file.fileName(),
                file.contentType(),
                file.sizeBytes(),
                etag,
                statusCode,
                created,
                Instant.now()
        );
    }

    /** 使用 Depth=0 的 PROPFIND 探测远程目录或文件是否已存在。 */
    private boolean resourceExists(String resourceUrl, String authHeader) {
        HttpResponse<String> resp = sendPropfind(resourceUrl, authHeader, "0");
        int code = resp.statusCode();
        if (code == 207 || code == 200) {
            return true;
        }
        if (code == 404) {
            return false;
        }
        validateRootStatus(code);
        return false;
    }

    /** 按目录层级逐段检查并在缺失时执行 MKCOL 创建。 */
    private boolean ensureDirectoryHierarchy(JianguoyunCredential credential, String normalizedDirectoryPath) {
        String root = credential.serverUrl().endsWith("/")
                ? credential.serverUrl().substring(0, credential.serverUrl().length() - 1)
                : credential.serverUrl();
        StringBuilder currentEncoded = new StringBuilder();
        boolean anyCreated = false;

        for (String segment : normalizedDirectoryPath.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            currentEncoded.append(JianguoyunCredential.encodePathSegments("/" + segment));
            String dirUrl = root + currentEncoded + "/";
            if (!resourceExists(dirUrl, credential.basicAuthorizationHeader())) {
                sendMkcol(dirUrl, credential.basicAuthorizationHeader());
                anyCreated = true;
            }
        }
        return anyCreated;
    }

    private HttpResponse<String> sendPropfind(String url, String authHeader, String depth) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(requestTimeout)
                .header("Authorization", authHeader)
                .header("Depth", depth)
                .header("Content-Type", "application/xml; charset=utf-8")
                .method("PROPFIND", HttpRequest.BodyPublishers.ofString(PROPFIND_BODY, StandardCharsets.UTF_8))
                .build();
        return execute(request, "查询坚果云 WebDAV 目录失败");
    }

    private void sendMkcol(String dirUrl, String authHeader) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(dirUrl))
                .timeout(requestTimeout)
                .header("Authorization", authHeader)
                .method("MKCOL", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> resp = execute(request, "创建坚果云工作目录失败");
        int code = resp.statusCode();
        // 201 Created 表示新建成功；405 Method Not Allowed 在 WebDAV 中常表示目录已存在
        if (code != 201 && code != 200 && code != 204 && code != 405) {
            validateRootStatus(code);
            throw new JianguoyunAuthException(ErrorCode.WEBDAV_ERROR,
                    "创建坚果云工作目录失败（HTTP " + code + "）");
        }
    }

    private HttpResponse<String> execute(HttpRequest request, String errorPrefix) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new JianguoyunAuthException(ErrorCode.WEBDAV_ERROR, errorPrefix + "：请求被中断", ex);
        } catch (IOException ex) {
            throw new JianguoyunAuthException(ErrorCode.WEBDAV_ERROR, errorPrefix + "：" + ex.getMessage(), ex);
        }
    }

    /** 校验 WebDAV PUT 上传响应状态码，200/201/204 视为成功。 */
    private static void validateUploadStatus(int statusCode) {
        if (statusCode == 201 || statusCode == 204 || statusCode == 200) {
            return;
        }
        if (statusCode == 401) {
            throw new JianguoyunAuthException(ErrorCode.AUTHENTICATION_FAILED,
                    "坚果云账号邮箱或第三方应用密码错误（HTTP 401），请确认填写的是第三方应用密码而非登录密码");
        }
        if (statusCode == 403) {
            throw new JianguoyunAuthException(ErrorCode.ACCESS_DENIED,
                    "坚果云拒绝上传文件（HTTP 403），请检查应用密码权限或稍后重试");
        }
        if (statusCode == 429) {
            throw new JianguoyunAuthException(ErrorCode.ACCESS_DENIED,
                    "坚果云 WebDAV 请求过于频繁（HTTP 429），请稍后再试");
        }
        throw new JianguoyunAuthException(ErrorCode.WEBDAV_ERROR,
                "上传文件到坚果云失败（HTTP " + statusCode + "）");
    }

    private static void validateRootStatus(int statusCode) {
        if (statusCode == 207 || statusCode == 200) {
            return;
        }
        if (statusCode == 401) {
            throw new JianguoyunAuthException(ErrorCode.AUTHENTICATION_FAILED,
                    "坚果云账号邮箱或第三方应用密码错误（HTTP 401），请确认填写的是第三方应用密码而非登录密码");
        }
        if (statusCode == 403) {
            throw new JianguoyunAuthException(ErrorCode.ACCESS_DENIED,
                    "坚果云拒绝访问（HTTP 403），请检查应用密码权限或稍后重试");
        }
        if (statusCode == 429) {
            throw new JianguoyunAuthException(ErrorCode.ACCESS_DENIED,
                    "坚果云 WebDAV 请求过于频繁（HTTP 429），请稍后再试");
        }
        throw new JianguoyunAuthException(ErrorCode.WEBDAV_ERROR,
                "坚果云 WebDAV 返回异常状态码：HTTP " + statusCode);
    }

    /** 从 WebDAV multistatus XML 中提取一级子目录/文件显示名，用于直观回显。 */
    static List<String> parseDisplayNames(String xmlBody) {
        if (xmlBody == null || xmlBody.isBlank()) {
            return List.of();
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setNamespaceAware(true);
            Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xmlBody)));
            NodeList nodes = doc.getElementsByTagNameNS("DAV:", "displayname");
            List<String> names = new ArrayList<>();
            for (int i = 0; i < nodes.getLength(); i++) {
                String text = nodes.item(i).getTextContent();
                if (text != null) {
                    String trimmed = text.trim();
                    if (!trimmed.isEmpty() && !"dav".equalsIgnoreCase(trimmed) && !names.contains(trimmed)) {
                        names.add(trimmed);
                    }
                }
            }
            return names;
        } catch (Exception ignored) {
            return List.of();
        }
    }
}