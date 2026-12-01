package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;

/**
 * 数据库备份并上传至坚果云的执行结果值对象。
 */
public record JianguoyunDatabaseBackupResult(
        String databaseName,
        String fileName,
        String remotePath,
        String relativePath,
        String remoteUrl,
        int tableCount,
        long totalRows,
        long sizeBytes,
        int statusCode,
        Instant backedUpAt
) {
}