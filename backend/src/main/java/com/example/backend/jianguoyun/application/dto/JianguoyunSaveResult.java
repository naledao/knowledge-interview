package com.example.backend.jianguoyun.application.dto;

import com.example.backend.jianguoyun.domain.model.JianguoyunAuthStatus;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;

/** 保存并校验坚果云配置后的综合响应。 */
public record JianguoyunSaveResult(
        JianguoyunAuthStatus status,
        JianguoyunConnectionCheckResult verification
) {
}