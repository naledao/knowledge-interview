package com.example.backend.jianguoyun.infrastructure.webdav;

import static org.junit.jupiter.api.Assertions.*;

import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadFile;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 坚果云 WebDAV 网关文件上传单元测试：验证自动建目录、PUT 上传、覆盖策略与异常映射。 */
class HttpClientJianguoyunWebDavGatewayUploadTests {
    private HttpServer server;
    private HttpClientJianguoyunWebDavGateway gateway;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/dav/";
        gateway = new HttpClientJianguoyunWebDavGateway(HttpClient.newHttpClient(), Duration.ofSeconds(5), Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void uploadsFileAndCreatesNestedDirectoriesAutomatically() {
        Set<String> dirs = new HashSet<>();
        dirs.add("/dav/我的坚果云/");
        Map<String, byte[]> files = new HashMap<>();
        Map<String, String> contentTypes = new HashMap<>();

        server.createContext("/dav/", exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("PROPFIND".equals(method)) {
                if (dirs.contains(path) || files.containsKey(path)) {
                    exchange.sendResponseHeaders(207, -1);
                } else {
                    exchange.sendResponseHeaders(404, -1);
                }
                exchange.close();
                return;
            }
            if ("MKCOL".equals(method)) {
                dirs.add(path);
                exchange.sendResponseHeaders(201, -1);
                exchange.close();
                return;
            }
            if ("PUT".equals(method)) {
                byte[] body = exchange.getRequestBody().readAllBytes();
                boolean existed = files.containsKey(path);
                files.put(path, body);
                contentTypes.put(path, exchange.getRequestHeaders().getFirst("Content-Type"));
                exchange.getResponseHeaders().add("ETag", "\"etag-001\"");
                exchange.sendResponseHeaders(existed ? 204 : 201, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
        });

        JianguoyunCredential credential = new JianguoyunCredential(baseUrl, "u@qq.com", "pass", "/我的坚果云/knowledge-interview");
        byte[] payload = "坚果云测试内容".getBytes(StandardCharsets.UTF_8);
        JianguoyunUploadFile uploadFile = JianguoyunUploadFile.of("attachments/2026", "测试文档.md", payload, "text/markdown");

        JianguoyunUploadResult result = gateway.uploadFile(credential, uploadFile);

        assertEquals("/我的坚果云/knowledge-interview/attachments/2026/测试文档.md", result.remotePath());
        assertEquals("attachments/2026/测试文档.md", result.relativePath());
        assertEquals("测试文档.md", result.fileName());
        assertEquals("text/markdown", result.contentType());
        assertEquals(payload.length, result.sizeBytes());
        assertEquals("\"etag-001\"", result.etag());
        assertEquals(201, result.statusCode());
        assertTrue(result.created());
        assertNotNull(result.uploadedAt());
        assertTrue(dirs.contains("/dav/我的坚果云/knowledge-interview/attachments/2026/"));
        assertArrayEquals(payload, files.get("/dav/我的坚果云/knowledge-interview/attachments/2026/测试文档.md"));
        assertEquals("text/markdown", contentTypes.get("/dav/我的坚果云/knowledge-interview/attachments/2026/测试文档.md"));
    }

    @Test
    void rejectsOverwriteWhenOverwriteIsFalseAndFileExists() {
        Set<String> existing = Set.of(
                "/dav/我的坚果云/",
                "/dav/我的坚果云/knowledge-interview/",
                "/dav/我的坚果云/knowledge-interview/demo.txt"
        );
        server.createContext("/dav/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("PROPFIND".equals(exchange.getRequestMethod()) && existing.contains(path)) {
                exchange.sendResponseHeaders(207, -1);
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
            exchange.close();
        });

        JianguoyunCredential credential = new JianguoyunCredential(baseUrl, "u@qq.com", "pass", "/我的坚果云/knowledge-interview");
        JianguoyunUploadFile uploadFile = new JianguoyunUploadFile("", "demo.txt", "abc".getBytes(StandardCharsets.UTF_8), "text/plain", false);

        JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class,
                () -> gateway.uploadFile(credential, uploadFile));
        assertEquals(ErrorCode.FILE_ALREADY_EXISTS, ex.errorCode());
    }
}