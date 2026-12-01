package com.example.backend.jianguoyun;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * 坚果云 WebDAV 认证探针测试。
 * 使用 JDK 17 原生 HttpClient 发送 WebDAV PROPFIND + HTTP Basic Auth，无需额外依赖。
 * 联调真实账号时，在运行前设置环境变量 JIANGUOYUN_USERNAME 与 JIANGUOYUN_APP_PASSWORD 即可。
 */
class JianguoyunWebDavAuthSmokeTest {
    private static final String DEFAULT_WEBDAV_URL = "https://dav.jianguoyun.com/dav/";

    /** 使用本地回环服务验证 PROPFIND + Basic Auth 报文格式与 207/401 状态判定。 */
    @Test
    void propfindBasicAuthProtocolCheck() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> capturedMethod = new AtomicReference<>();
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedDepth = new AtomicReference<>();
        server.createContext("/dav/", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedDepth.set(exchange.getRequestHeaders().getFirst("Depth"));
            String expected = basicAuthHeader("demo@example.com", "app-pass-123");
            if (expected.equals(capturedAuth.get())) {
                byte[] xml = ("<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                        + "<d:multistatus xmlns:d=\"DAV:\"><d:response><d:href>/dav/</d:href></d:response></d:multistatus>")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
                exchange.sendResponseHeaders(207, xml.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(xml);
                }
            } else {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/dav/";
            HttpResponse<String> ok = sendPropfind(url, "demo@example.com", "app-pass-123", "1");
            assertEquals(207, ok.statusCode());
            assertEquals("PROPFIND", capturedMethod.get());
            assertEquals("1", capturedDepth.get());
            assertTrue(ok.body().contains("multistatus"));

            HttpResponse<String> denied = sendPropfind(url, "demo@example.com", "wrong-pass", "0");
            assertEquals(401, denied.statusCode());
        } finally {
            server.stop(0);
        }
    }

    /**
     * 真实坚果云 WebDAV 认证联调测试。
     * 未配置环境变量时自动跳过；配置后向坚果云发送 PROPFIND(Depth: 1) 验证返回 207 Multi-Status。
     */
    @Test
    void liveJianguoyunWebDavAuthentication() throws Exception {
        String username = readParam("jianguoyun.username", "JIANGUOYUN_USERNAME");
        String appPassword = readParam("jianguoyun.appPassword", "JIANGUOYUN_APP_PASSWORD");
        String webdavUrl = readParam("jianguoyun.webdavUrl", "JIANGUOYUN_WEBDAV_URL");
        if (webdavUrl == null || webdavUrl.isBlank()) {
            webdavUrl = DEFAULT_WEBDAV_URL;
        }

        Assumptions.assumeTrue(
                username != null && !username.isBlank() && appPassword != null && !appPassword.isBlank(),
                "未设置 JIANGUOYUN_USERNAME / JIANGUOYUN_APP_PASSWORD，跳过真实坚果云联调测试"
        );

        HttpResponse<String> response = sendPropfind(webdavUrl, username.trim(), appPassword.trim(), "1");
        System.out.println("坚果云 WebDAV 响应状态码: " + response.statusCode());
        String bodyPreview = response.body() == null ? "" : response.body();
        System.out.println("响应体预览: " + (bodyPreview.length() > 600 ? bodyPreview.substring(0, 600) + "..." : bodyPreview));

        assertEquals(207, response.statusCode(),
                "坚果云 WebDAV 认证失败（期望 207 Multi-Status，实际 HTTP " + response.statusCode() + "），请检查邮箱与第三方应用密码");
        assertTrue(bodyPreview.toLowerCase().contains("multistatus"), "返回内容应包含 WebDAV multistatus XML");
    }

    /** 发送标准 WebDAV PROPFIND 请求以校验认证并列举目录。 */
    private static HttpResponse<String> sendPropfind(String url, String username, String appPassword, String depth)
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        String propfindBody = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:displayname/><d:resourcetype/></d:prop></d:propfind>";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", basicAuthHeader(username, appPassword))
                .header("Depth", depth)
                .header("Content-Type", "application/xml; charset=utf-8")
                .method("PROPFIND", HttpRequest.BodyPublishers.ofString(propfindBody, StandardCharsets.UTF_8))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String basicAuthHeader(String username, String password) {
        String raw = username + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String readParam(String sysProp, String envName) {
        String prop = System.getProperty(sysProp);
        if (prop != null && !prop.isBlank()) {
            return prop;
        }
        return System.getenv(envName);
    }
}