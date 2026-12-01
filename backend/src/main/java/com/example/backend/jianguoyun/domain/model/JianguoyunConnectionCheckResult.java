package com.example.backend.jianguoyun.domain.model;

import java.util.List;

/** 坚果云 WebDAV 连通性校验结果值对象。 */
public record JianguoyunConnectionCheckResult(
        boolean connected,
        int statusCode,
        boolean basePathReady,
        boolean basePathCreated,
        List<String> rootEntries,
        String message
) {
}