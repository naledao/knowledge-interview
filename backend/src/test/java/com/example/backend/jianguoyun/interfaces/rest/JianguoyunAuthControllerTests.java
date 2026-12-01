package com.example.backend.jianguoyun.interfaces.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.jianguoyun.application.JianguoyunAuthApplicationService;
import com.example.backend.jianguoyun.application.dto.JianguoyunSaveResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthStatus;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 坚果云认证 REST 控制器测试。 */
class JianguoyunAuthControllerTests {
    private JianguoyunAuthApplicationService authService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        authService = mock(JianguoyunAuthApplicationService.class);
        mvc = MockMvcBuilders.standaloneSetup(new JianguoyunAuthController(authService)).build();
    }

    @Test
    void statusTestSaveAndDisconnectEndpointsWork() throws Exception {
        Instant now = Instant.parse("2026-12-01T15:00:00Z");
        JianguoyunAuthStatus connected = new JianguoyunAuthStatus(
                true, "https://dav.jianguoyun.com/dav/", "u@qq.com", true, "/我的坚果云/knowledge-interview", now, now);
        JianguoyunConnectionCheckResult check = new JianguoyunConnectionCheckResult(
                true, 207, true, false, List.of("我的坚果云"), "WebDAV 认证成功");
        when(authService.getStatus()).thenReturn(connected);
        when(authService.testConnection(any())).thenReturn(check);
        when(authService.saveAndConnect(any())).thenReturn(new JianguoyunSaveResult(connected, check));

        mvc.perform(get("/api/jianguoyun/auth/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.username").value("u@qq.com"));

        mvc.perform(post("/api/jianguoyun/auth/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serverUrl\":\"https://dav.jianguoyun.com/dav/\",\"username\":\"u@qq.com\",\"appPassword\":\"p\",\"basePath\":\"/我的坚果云/knowledge-interview\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(207));

        mvc.perform(put("/api/jianguoyun/auth/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serverUrl\":\"https://dav.jianguoyun.com/dav/\",\"username\":\"u@qq.com\",\"appPassword\":\"p\",\"basePath\":\"/我的坚果云/knowledge-interview\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.connected").value(true));

        mvc.perform(delete("/api/jianguoyun/auth"))
                .andExpect(status().isNoContent());
        verify(authService).disconnect();
    }

    @Test
    void mapsAuthErrorsToProblemDetail() throws Exception {
        when(authService.testConnection(any()))
                .thenThrow(new JianguoyunAuthException(ErrorCode.AUTHENTICATION_FAILED, "密码错误"));
        mvc.perform(post("/api/jianguoyun/auth/test"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("AUTHENTICATION_FAILED"));
    }
}