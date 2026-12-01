package com.example.backend.jianguoyun.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.example.backend.jianguoyun.domain.gateway.DatabaseBackupExporter;
import com.example.backend.jianguoyun.domain.model.DatabaseBackupSnapshot;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.model.JianguoyunDatabaseBackupResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 坚果云数据库备份应用服务单元测试。 */
class JianguoyunDatabaseBackupApplicationServiceTests {
    private JianguoyunAuthApplicationService authService;
    private DatabaseBackupExporter exporter;
    private JianguoyunFileApplicationService fileService;
    private JianguoyunDatabaseBackupApplicationService backupService;

    @BeforeEach
    void setUp() {
        authService = mock(JianguoyunAuthApplicationService.class);
        exporter = mock(DatabaseBackupExporter.class);
        fileService = mock(JianguoyunFileApplicationService.class);
        backupService = new JianguoyunDatabaseBackupApplicationService(authService, exporter, fileService);
    }

    @Test
    void exportsSnapshotAndUploadsToDefaultBackupDirectory() {
        when(authService.requireActiveCredential()).thenReturn(new JianguoyunCredential(
                "https://dav.jianguoyun.com/dav/", "u@qq.com", "pass", "/我的坚果云/knowledge-interview"));
        byte[] sqlBytes = "-- sql".getBytes(StandardCharsets.UTF_8);
        Instant now = Instant.parse("2026-12-01T09:30:00Z");
        when(exporter.exportSqlSnapshot()).thenReturn(
                new DatabaseBackupSnapshot("knowledge_interview", "backup-knowledge_interview-20261201-173000.sql", 6, 120L, sqlBytes, now));
        when(fileService.upload(eq("backups/database"), eq("backup-knowledge_interview-20261201-173000.sql"), any(byte[].class), eq("application/sql; charset=utf-8"), eq(true)))
                .thenReturn(new JianguoyunUploadResult(
                        "/我的坚果云/knowledge-interview/backups/database/backup-knowledge_interview-20261201-173000.sql",
                        "backups/database/backup-knowledge_interview-20261201-173000.sql",
                        "https://dav.jianguoyun.com/dav/...",
                        "backup-knowledge_interview-20261201-173000.sql",
                        "application/sql; charset=utf-8",
                        sqlBytes.length,
                        "",
                        201,
                        true,
                        now
                ));

        JianguoyunDatabaseBackupResult result = backupService.backupToJianguoyun();

        assertEquals("knowledge_interview", result.databaseName());
        assertEquals(6, result.tableCount());
        assertEquals(120L, result.totalRows());
        assertEquals(201, result.statusCode());
        assertTrue(result.remotePath().endsWith("backup-knowledge_interview-20261201-173000.sql"));
    }

    @Test
    void failsFastBeforeExportingWhenJianguoyunNotConnected() {
        when(authService.requireActiveCredential())
                .thenThrow(new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未配置坚果云连接"));

        JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class, () -> backupService.backupToJianguoyun());
        assertEquals(ErrorCode.NOT_CONNECTED, ex.errorCode());
        verifyNoInteractions(exporter, fileService);
    }
}