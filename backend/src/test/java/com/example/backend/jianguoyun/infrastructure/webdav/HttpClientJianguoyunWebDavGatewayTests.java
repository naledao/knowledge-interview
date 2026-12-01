package com.example.backend.jianguoyun.infrastructure.webdav;

import static org.junit.jupiter.api.Assertions.*;

import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 坚果云 WebDAV 网关单元测试：使用本地回环服务验证 PROPFIND、目录自动创建与 401 映射。 */
class HttpClientJianguoyunWebDavGatewayTests {
    private HttpServer server;
    private HttpClientJianguoyunWebDavGateway gateway;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/dav/";
        gateway = new HttpClientJianguoyunWebDavGateway(HttpClient.newHttpClient(), Duration.ofSeconds(5));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void verifiesAuthAndCreatesMissingDirectoryHierarchy() {
        Set<String> createdDirs = new HashSet<>();
        createdDirs.add("/dav/我的坚果云/");
        server.createContext("/dav/", exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("PROPFIND".equals(method)) {
                if ("/dav/".equals(path)) {
                    writeXml(exchange, 207, "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"><d:response><d:propstat><d:prop><d:displayname>dav</d:displayname></d:prop></d:propstat></d:response><d:response><d:propstat><d:prop><d:displayname>我的坚果云</d:displayname></d:prop></d:propstat></d:response></d:multistatus>");
                    return;
                }
                if (createdDirs.contains(path)) {
                    writeXml(exchange, 207, "<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"/>");
                } else {
                    exchange.sendResponseHeaders(404, -1);
                    exchange.close();
                }
                return;
            }
            if ("MKCOL".equals(method)) {
                createdDirs.add(path);
                exchange.sendResponseHeaders(201, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
        });

        JianguoyunCredential credential = new JianguoyunCredential(baseUrl, "u@qq.com", "pass", "/我的坚果云/knowledge-interview");
        JianguoyunConnectionCheckResult result = gateway.verifyAndPrepare(credential, true);

        assertTrue(result.connected());
        assertTrue(result.basePathReady());
        assertTrue(result.basePathCreated());
        assertTrue(result.rootEntries().contains("我的坚果云"));
        assertTrue(createdDirs.contains("/dav/我的坚果云/knowledge-interview/"));
    }

    @Test
    void translatesUnauthorizedToAuthenticationFailed() {
        server.createContext("/dav/", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        JianguoyunCredential credential = new JianguoyunCredential(baseUrl, "u@qq.com", "bad", "/我的坚果云/knowledge-interview");
        JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class,
                () -> gateway.verifyAndPrepare(credential, false));
        assertEquals(ErrorCode.AUTHENTICATION_FAILED, ex.errorCode());
    }

    private static void writeXml(com.sun.net.httpserver.HttpExchange exchange, int status, String xml) throws IOException {
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}