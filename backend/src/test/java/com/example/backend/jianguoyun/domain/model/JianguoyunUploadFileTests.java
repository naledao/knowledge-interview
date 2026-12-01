package com.example.backend.jianguoyun.domain.model;

import static org.junit.jupiter.api.Assertions.*;

import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** 坚果云待上传文件值对象单元测试：校验路径规范化、防穿越与远程地址计算。 */
class JianguoyunUploadFileTests {

    @Test
    void normalizesRelativeDirectoryAndComputesRemotePaths() {
        JianguoyunCredential credential = new JianguoyunCredential(
                "https://dav.jianguoyun.com/dav/",
                "user@example.com",
                "app-pass",
                "/我的坚果云/knowledge-interview"
        );
        byte[] bytes = "hello world".getBytes(StandardCharsets.UTF_8);
        JianguoyunUploadFile file = JianguoyunUploadFile.of("\\attachments//2026/中文目录/", "笔记 1.md", bytes, "  ");

        assertEquals("attachments/2026/中文目录", file.relativeDirectory());
        assertEquals("笔记 1.md", file.fileName());
        assertEquals("attachments/2026/中文目录/笔记 1.md", file.relativePath());
        assertEquals(JianguoyunUploadFile.DEFAULT_CONTENT_TYPE, file.contentType());
        assertEquals(bytes.length, file.sizeBytes());
        assertTrue(file.overwrite());
        assertEquals("/我的坚果云/knowledge-interview/attachments/2026/中文目录", file.resolveRemoteDirectory(credential));
        assertEquals("/我的坚果云/knowledge-interview/attachments/2026/中文目录/笔记 1.md", file.resolveRemotePath(credential));
        assertTrue(file.resolveRemoteUrl(credential).startsWith("https://dav.jianguoyun.com/dav/"));
        assertTrue(file.resolveRemoteUrl(credential).endsWith("%201.md"));
    }

    @Test
    void rejectsPathTraversalAndInvalidFileName() {
        byte[] data = "x".getBytes(StandardCharsets.UTF_8);

        JianguoyunAuthException dirEx = assertThrows(JianguoyunAuthException.class,
                () -> JianguoyunUploadFile.of("../secret", "a.txt", data, "text/plain"));
        assertEquals(ErrorCode.INVALID_FILE, dirEx.errorCode());

        JianguoyunAuthException nameSlashEx = assertThrows(JianguoyunAuthException.class,
                () -> JianguoyunUploadFile.of("docs", "sub/a.txt", data, "text/plain"));
        assertEquals(ErrorCode.INVALID_FILE, nameSlashEx.errorCode());

        JianguoyunAuthException emptyNameEx = assertThrows(JianguoyunAuthException.class,
                () -> JianguoyunUploadFile.of("docs", "   ", data, "text/plain"));
        assertEquals(ErrorCode.INVALID_FILE, emptyNameEx.errorCode());

        JianguoyunAuthException nullContentEx = assertThrows(JianguoyunAuthException.class,
                () -> JianguoyunUploadFile.of("docs", "a.txt", null, "text/plain"));
        assertEquals(ErrorCode.INVALID_FILE, nullContentEx.errorCode());
    }
}