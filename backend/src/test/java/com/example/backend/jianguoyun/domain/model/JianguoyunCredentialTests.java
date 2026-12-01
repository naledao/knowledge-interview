package com.example.backend.jianguoyun.domain.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** 坚果云凭据值对象单元测试：校验 URL 规范化、中文路径编码与 Basic Auth 请求头。 */
class JianguoyunCredentialTests {

    @Test
    void normalizesServerUrlAndBasePathAndEncodesChineseSegments() {
        JianguoyunCredential credential = new JianguoyunCredential(
                "https://dav.jianguoyun.com/dav",
                "2419646091@qq.com",
                "app-pass-123",
                "我的坚果云/knowledge-interview/"
        );

        assertEquals("https://dav.jianguoyun.com/dav/", credential.serverUrl());
        assertEquals("/我的坚果云/knowledge-interview", credential.basePath());
        assertTrue(credential.basicAuthorizationHeader().startsWith("Basic "));
        assertTrue(credential.targetDirectoryUrl().startsWith("https://dav.jianguoyun.com/dav/"));
        assertTrue(credential.targetDirectoryUrl().endsWith("/knowledge-interview/"));
        assertFalse(credential.targetDirectoryUrl().contains("我的坚果云"));
    }

    @Test
    void rejectsBlankUsernamePasswordOrParentTraversal() {
        assertThrows(JianguoyunAuthException.class,
                () -> new JianguoyunCredential("https://dav.jianguoyun.com/dav/", "", "secret", "/我的坚果云"));
        assertThrows(JianguoyunAuthException.class,
                () -> new JianguoyunCredential("https://dav.jianguoyun.com/dav/", "u@qq.com", "", "/我的坚果云"));
        assertThrows(JianguoyunAuthException.class,
                () -> new JianguoyunCredential("https://dav.jianguoyun.com/dav/", "u@qq.com", "secret", "/../etc"));
    }
}