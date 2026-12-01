package com.example.backend.jianguoyun.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.example.backend.jianguoyun.application.dto.JianguoyunSaveResult;
import com.example.backend.jianguoyun.application.dto.SaveJianguoyunConfigCommand;
import com.example.backend.jianguoyun.domain.gateway.JianguoyunWebDavGateway;
import com.example.backend.jianguoyun.domain.model.JianguoyunAccountConfig;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.repository.JianguoyunAccountConfigRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 坚果云认证应用服务单元测试。 */
class JianguoyunAuthApplicationServiceTests {
    private JianguoyunAccountConfigRepository repository;
    private JianguoyunWebDavGateway gateway;
    private Instant now;
    private JianguoyunAuthApplicationService service;

    @BeforeEach
    void setUp() {
        repository = mock(JianguoyunAccountConfigRepository.class);
        gateway = mock(JianguoyunWebDavGateway.class);
        now = Instant.parse("2026-12-01T15:00:00Z");
        service = new JianguoyunAuthApplicationService(repository, gateway, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void saveAndConnectVerifiesPreparesDirectoryAndPersists() {
        when(repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY)).thenReturn(Optional.empty());
        JianguoyunConnectionCheckResult check = new JianguoyunConnectionCheckResult(
                true, 207, true, true, List.of("我的坚果云"), "认证成功");
        when(gateway.verifyAndPrepare(any(JianguoyunCredential.class), eq(true))).thenReturn(check);

        JianguoyunSaveResult result = service.saveAndConnect(new SaveJianguoyunConfigCommand(
                "https://dav.jianguoyun.com/dav/", "user@qq.com", "pass-123", "/我的坚果云/knowledge-interview"));

        assertTrue(result.status().connected());
        assertEquals("user@qq.com", result.status().username());
        assertTrue(result.status().hasAppPassword());
        assertEquals(now, result.status().lastVerifiedAt());
        verify(repository).save(any(JianguoyunAccountConfig.class));
    }

    @Test
    void saveAndConnectReusesExistingAppPasswordWhenBlank() {
        JianguoyunAccountConfig existing = new JianguoyunAccountConfig(
                JianguoyunAccountConfig.DEFAULT_CONFIG_KEY,
                new JianguoyunCredential("https://dav.jianguoyun.com/dav/", "user@qq.com", "old-pass", "/我的坚果云/old"),
                now.minusSeconds(600), now.minusSeconds(1200), now.minusSeconds(600));
        when(repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY)).thenReturn(Optional.of(existing));
        when(gateway.verifyAndPrepare(any(JianguoyunCredential.class), eq(true)))
                .thenReturn(new JianguoyunConnectionCheckResult(true, 207, true, false, List.of("我的坚果云"), "ok"));

        service.saveAndConnect(new SaveJianguoyunConfigCommand(
                "https://dav.jianguoyun.com/dav/", "user@qq.com", "", "/我的坚果云/new"));

        ArgumentCaptor<JianguoyunAccountConfig> captor = ArgumentCaptor.forClass(JianguoyunAccountConfig.class);
        verify(repository).save(captor.capture());
        assertEquals("old-pass", captor.getValue().credential().appPassword());
        assertEquals("/我的坚果云/new", captor.getValue().credential().basePath());
    }

    @Test
    void requireActiveCredentialThrowsWhenDisconnected() {
        when(repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY)).thenReturn(Optional.empty());
        JianguoyunAuthException ex = assertThrows(JianguoyunAuthException.class, () -> service.requireActiveCredential());
        assertEquals(ErrorCode.NOT_CONNECTED, ex.errorCode());
    }
}