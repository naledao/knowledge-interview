package com.example.backend.jianguoyun.domain.gateway;

import com.example.backend.jianguoyun.domain.model.DatabaseBackupSnapshot;

/** 数据库备份导出端口：负责将当前数据库结构与数据导出为可恢复的 SQL 快照。 */
public interface DatabaseBackupExporter {
    /** 导出当前数据库的完整 SQL 快照。 */
    DatabaseBackupSnapshot exportSqlSnapshot();
}