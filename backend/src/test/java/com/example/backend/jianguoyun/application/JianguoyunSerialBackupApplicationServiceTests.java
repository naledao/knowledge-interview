package com.example.backend.jianguoyun.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunBackupSubmission;
import com.example.backend.jianguoyun.domain.model.JianguoyunDatabaseBackupResult;
import com.example.backend.jianguoyun.infrastructure.executor.SerialBackupTaskExecutor;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 数据库备份串行编排应用服务单元测试（提交即返回，不等待执行结果）。 */
class JianguoyunSerialBackupApplicationServiceTests {
    private static final JianguoyunDatabaseBackupResult RESULT = new JianguoyunDatabaseBackupResult(
            "knowledge_interview", "backup.sql", "/remote/backup.sql", "backups/database/backup.sql",
            "https://dav.jianguoyun.com/dav/...", 6, 100L, 2048L, 201, Instant.parse("2026-12-02T00:00:00Z"));

    private final JianguoyunAuthApplicationService authService = mock(JianguoyunAuthApplicationService.class);
    private final JianguoyunDatabaseBackupApplicationService backupService =
            mock(JianguoyunDatabaseBackupApplicationService.class);
    private SerialBackupTaskExecutor executor;

    @AfterEach
    void tearDown() {
        if (executor != null) {
            executor.destroy();
        }
    }

    private JianguoyunSerialBackupApplicationService newService(int queueCapacity) {
        executor = new SerialBackupTaskExecutor(queueCapacity);
        return new JianguoyunSerialBackupApplicationService(authService, backupService, executor);
    }

    @Test
    void returnsAcceptedWithoutWaitingForBackup() {
        CountDownLatch release = new CountDownLatch(1);
        when(backupService.backupToJianguoyun()).thenAnswer(invocation -> {
            release.await(5, TimeUnit.SECONDS);
            return RESULT;
        });
        JianguoyunSerialBackupApplicationService service = newService(5);

        try {
            // 备份任务被阻塞时，提交仍应立即返回
            JianguoyunBackupSubmission submission =
                    assertTimeoutPreemptively(Duration.ofSeconds(2), service::submitBackup);
            assertEquals("ACCEPTED", submission.status());
            assertEquals(0, submission.pendingTasksAhead());
        } finally {
            release.countDown();
        }
    }

    @Test
    void runsBackupInBackground() {
        when(backupService.backupToJianguoyun()).thenReturn(RESULT);

        newService(5).submitBackup();

        verify(backupService, timeout(2000)).backupToJianguoyun();
    }

    @Test
    void failsFastWhenJianguoyunNotConnected() {
        doThrow(new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未连接坚果云"))
                .when(authService).requireActiveCredential();
        JianguoyunSerialBackupApplicationService service = newService(5);

        JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class, service::submitBackup);

        assertEquals(ErrorCode.NOT_CONNECTED, ex.errorCode());
        verify(backupService, never()).backupToJianguoyun();
    }

    @Test
    void backgroundFailureDoesNotPropagateToCaller() {
        when(backupService.backupToJianguoyun()).thenThrow(new IllegalStateException("boom"));

        JianguoyunBackupSubmission submission = newService(5).submitBackup();

        assertEquals("ACCEPTED", submission.status());
        verify(backupService, timeout(2000)).backupToJianguoyun();
    }

    @Test
    void rejectsWhenQueueIsFull() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(backupService.backupToJianguoyun()).thenAnswer(invocation -> {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return RESULT;
        });
        JianguoyunSerialBackupApplicationService service = newService(1);

        try {
            service.submitBackup();
            assertTrue(started.await(5, TimeUnit.SECONDS));
            JianguoyunBackupSubmission queued = service.submitBackup();
            assertEquals(1, queued.pendingTasksAhead());

            JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class, service::submitBackup);
            assertEquals(ErrorCode.BACKUP_BUSY, ex.errorCode());
        } finally {
            release.countDown();
        }
    }
}