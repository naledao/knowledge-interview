package com.example.backend.jianguoyun.interfaces.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.jianguoyun.application.JianguoyunFileApplicationService;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 坚果云通用文件上传 REST 控制器测试。 */
class JianguoyunFileControllerTests {
    private JianguoyunFileApplicationService fileService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        fileService = mock(JianguoyunFileApplicationService.class);
        mvc = MockMvcBuilders.standaloneSetup(new JianguoyunFileController(fileService)).build();
    }

    @Test
    void uploadsMultipartFileAndReturnsMetadata() throws Exception {
        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "demo.md", "text/markdown", "# hello".getBytes(StandardCharsets.UTF_8));
        JianguoyunUploadResult result = new JianguoyunUploadResult(
                "/我的坚果云/knowledge-interview/attachments/demo.md",
                "attachments/demo.md",
                "https://dav.jianguoyun.com/dav/%E6%88%91%E7%9A%84%E5%9D%9A%E6%9E%9C%E4%BA%91/knowledge-interview/attachments/demo.md",
                "demo.md",
                "text/markdown",
                7L,
                "\"e1\"",
                201,
                true,
                Instant.parse("2026-12-01T15:30:00Z")
        );
        when(fileService.upload(eq("attachments"), any(), eq("custom.md"), eq(false))).thenReturn(result);

        mvc.perform(multipart("/api/jianguoyun/files/upload")
                        .file(multipartFile)
                        .param("directory", "attachments")
                        .param("fileName", "custom.md")
                        .param("overwrite", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remotePath").value("/我的坚果云/knowledge-interview/attachments/demo.md"))
                .andExpect(jsonPath("$.fileName").value("demo.md"))
                .andExpect(jsonPath("$.created").value(true));
    }

    @Test
    void mapsFileConflictAndNotConnectedToProblemDetail() throws Exception {
        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "demo.txt", "text/plain", "hi".getBytes(StandardCharsets.UTF_8));

        doThrow(new JianguoyunAuthException(ErrorCode.FILE_ALREADY_EXISTS, "目标文件已存在"))
                .when(fileService).upload(any(), any(), any(), eq(false));
        mvc.perform(multipart("/api/jianguoyun/files/upload")
                        .file(multipartFile)
                        .param("overwrite", "false"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("FILE_ALREADY_EXISTS"));

        doThrow(new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未连接坚果云"))
                .when(fileService).upload(any(), any(), any(), eq(true));
        mvc.perform(multipart("/api/jianguoyun/files/upload")
                        .file(multipartFile))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_CONNECTED"));
    }
}