package com.example.backend.jianguoyun.interfaces.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.jianguoyun.application.JianguoyunDatabaseBackupApplicationService;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunDatabaseBackupResult;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 坚果云数据库备份 REST 控制器测试。 */
class JianguoyunBackupControllerTests {
    private JianguoyunDatabaseBackupApplicationService backupService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        backupService = mock(JianguoyunDatabaseBackupApplicationService.class);
        mvc = MockMvcBuilders.standaloneSetup(new JianguoyunBackupController(backupService)).build();
    }

    @Test
    void triggersDatabaseBackupAndReturnsSummary() throws Exception {
        JianguoyunDatabaseBackupResult result = new JianguoyunDatabaseBackupResult(
                "knowledge_interview",
                "backup-knowledge_interview-20261201-173000.sql",
                "/我的坚果云/knowledge-interview/backups/database/backup-knowledge_interview-20261201-173000.sql",
                "backups/database/backup-knowledge_interview-20261201-173000.sql",
                "https://dav.jianguoyun.com/dav/...",
                7,
                240L,
                10240L,
                201,
                Instant.parse("2026-12-01T09:30:00Z")
        );
        when(backupService.backupToJianguoyun(null)).thenReturn(result);

        mvc.perform(post("/api/jianguoyun/backups/database"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.databaseName").value("knowledge_interview"))
                .andExpect(jsonPath("$.tableCount").value(7))
                .andExpect(jsonPath("$.totalRows").value(240));
    }

    @Test
    void mapsBackupErrorsToProblemDetail() throws Exception {
        doThrow(new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未配置坚果云"))
                .when(backupService).backupToJianguoyun(any());
        mvc.perform(post("/api/jianguoyun/backups/database"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_CONNECTED"));

        doThrow(new JianguoyunAuthException(ErrorCode.BACKUP_EXPORT_FAILED, "导出失败"))
                .when(backupService).backupToJianguoyun(any());
        mvc.perform(post("/api/jianguoyun/backups/database"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value("BACKUP_EXPORT_FAILED"));
    }
}