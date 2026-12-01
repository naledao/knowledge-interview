package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * 数据库 SQL 备份快照值对象。
 * 封装导出的数据库名、备份文件名、表数量、总行数、SQL 字节内容与导出时间。
 */
public final class DatabaseBackupSnapshot {
    private final String databaseName;
    private final String fileName;
    private final int tableCount;
    private final long totalRows;
    private final byte[] sqlContent;
    private final Instant exportedAt;

    public DatabaseBackupSnapshot(
            String databaseName,
            String fileName,
            int tableCount,
            long totalRows,
            byte[] sqlContent,
            Instant exportedAt
    ) {
        this.databaseName = Objects.requireNonNull(databaseName, "databaseName 不能为空");
        this.fileName = Objects.requireNonNull(fileName, "fileName 不能为空");
        this.tableCount = tableCount;
        this.totalRows = totalRows;
        this.sqlContent = Objects.requireNonNull(sqlContent, "sqlContent 不能为空").clone();
        this.exportedAt = Objects.requireNonNull(exportedAt, "exportedAt 不能为空");
    }

    public String databaseName() { return databaseName; }
    public String fileName() { return fileName; }
    public int tableCount() { return tableCount; }
    public long totalRows() { return totalRows; }
    /** 返回 SQL 备份字节内容的防御性副本。 */
    public byte[] sqlContent() { return sqlContent.clone(); }
    public long sizeBytes() { return sqlContent.length; }
    public Instant exportedAt() { return exportedAt; }
}