package com.example.backend.jianguoyun.infrastructure.backup;

import com.example.backend.jianguoyun.domain.gateway.DatabaseBackupExporter;
import com.example.backend.jianguoyun.domain.model.DatabaseBackupSnapshot;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/**
 * 基于 JDBC 的 MySQL 数据库 SQL 备份导出器。
 * 无需依赖本机安装 mysqldump 命令行工具，直接通过当前数据源导出全部表的建表 DDL 与数据 INSERT 语句。
 */
@Component
public class JdbcMysqlDatabaseBackupExporter implements DatabaseBackupExporter {
    private static final DateTimeFormatter FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final ZoneId BACKUP_ZONE = ZoneId.of("Asia/Shanghai");

    private final DataSource dataSource;

    public JdbcMysqlDatabaseBackupExporter(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public DatabaseBackupSnapshot exportSqlSnapshot() {
        Instant exportedAt = Instant.now();
        StringBuilder sql = new StringBuilder(16384);
        long totalRows = 0L;

        try (Connection conn = dataSource.getConnection()) {
            String databaseName = resolveDatabaseName(conn);
            List<String> tables = listBaseTables(conn);

            sql.append("-- ============================================================\n");
            sql.append("-- 个人知识库 MySQL 数据库备份\n");
            sql.append("-- Database: ").append(databaseName).append('\n');
            sql.append("-- Exported At (UTC): ").append(exportedAt).append('\n');
            sql.append("-- Tables: ").append(tables.size()).append('\n');
            sql.append("-- ============================================================\n\n");
            sql.append("SET NAMES utf8mb4;\n");
            sql.append("SET FOREIGN_KEY_CHECKS = 0;\n\n");

            for (String table : tables) {
                String quotedTable = quoteIdentifier(table);
                String createSql = fetchCreateTableSql(conn, quotedTable);
                sql.append("-- ----------------------------\n");
                sql.append("-- Table structure for ").append(table).append('\n');
                sql.append("-- ----------------------------\n");
                sql.append("DROP TABLE IF EXISTS ").append(quotedTable).append(";\n");
                sql.append(createSql).append(";\n\n");

                long tableRows = appendTableData(conn, table, quotedTable, sql);
                totalRows += tableRows;
            }

            sql.append("SET FOREIGN_KEY_CHECKS = 1;\n");

            String timestamp = FILE_TIME_FORMATTER.format(exportedAt.atZone(BACKUP_ZONE));
            String safeDbName = sanitizeFileSegment(databaseName);
            String fileName = "backup-" + safeDbName + "-" + timestamp + ".sql";
            byte[] bytes = sql.toString().getBytes(StandardCharsets.UTF_8);

            return new DatabaseBackupSnapshot(databaseName, fileName, tables.size(), totalRows, bytes, exportedAt);
        } catch (SQLException ex) {
            throw new JianguoyunAuthException(ErrorCode.BACKUP_EXPORT_FAILED,
                    "导出 MySQL 数据库备份失败：" + ex.getMessage(), ex);
        }
    }

    /** 查询当前连接所在的数据库名。 */
    private String resolveDatabaseName(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT DATABASE()")) {
            if (rs.next()) {
                String name = rs.getString(1);
                if (name != null && !name.isBlank()) {
                    return name.trim();
                }
            }
        }
        String catalog = conn.getCatalog();
        return (catalog != null && !catalog.isBlank()) ? catalog.trim() : "knowledge_interview";
    }

    /** 列出当前数据库下的全部物理基表（按表名排序）。 */
    private List<String> listBaseTables(Connection conn) throws SQLException {
        List<String> tables = new ArrayList<>();
        String query = "SELECT TABLE_NAME FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' "
                + "ORDER BY TABLE_NAME ASC";
        try (PreparedStatement ps = conn.prepareStatement(query);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String tableName = rs.getString(1);
                if (tableName != null && !tableName.isBlank()) {
                    tables.add(tableName);
                }
            }
        }
        return tables;
    }

    /** 获取单张表的 SHOW CREATE TABLE 建表语句。 */
    private String fetchCreateTableSql(Connection conn, String quotedTable) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW CREATE TABLE " + quotedTable)) {
            if (rs.next()) {
                return rs.getString(2);
            }
            throw new SQLException("无法读取建表语句：" + quotedTable);
        }
    }

    /** 读取单张表的全部记录并追加为标准 INSERT INTO 语句。 */
    private long appendTableData(Connection conn, String rawTable, String quotedTable, StringBuilder sql)
            throws SQLException {
        long rowCount = 0L;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM " + quotedTable)) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            StringBuilder columnsClause = new StringBuilder();
            for (int i = 1; i <= columnCount; i++) {
                if (i > 1) {
                    columnsClause.append(", ");
                }
                columnsClause.append(quoteIdentifier(meta.getColumnName(i)));
            }

            boolean headerWritten = false;
            while (rs.next()) {
                if (!headerWritten) {
                    sql.append("-- Records of ").append(rawTable).append('\n');
                    headerWritten = true;
                }
                sql.append("INSERT INTO ").append(quotedTable)
                        .append(" (").append(columnsClause).append(") VALUES (");
                for (int i = 1; i <= columnCount; i++) {
                    if (i > 1) {
                        sql.append(", ");
                    }
                    sql.append(formatSqlLiteral(rs.getObject(i)));
                }
                sql.append(");\n");
                rowCount++;
            }
            if (headerWritten) {
                sql.append('\n');
            }
        }
        return rowCount;
    }

    /** 将 JDBC 字段值安全转义为 MySQL SQL 字面量。 */
    static String formatSqlLiteral(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Boolean boolVal) {
            return boolVal ? "1" : "0";
        }
        if (value instanceof Number) {
            return value.toString();
        }
        if (value instanceof byte[] bytes) {
            if (bytes.length == 0) {
                return "''";
            }
            return "X'" + HexFormat.of().formatHex(bytes) + "'";
        }
        if (value instanceof Timestamp ts) {
            return "'" + escapeSqlString(ts.toString()) + "'";
        }
        if (value instanceof LocalDateTime ldt) {
            return "'" + escapeSqlString(ldt.toString().replace('T', ' ')) + "'";
        }
        return "'" + escapeSqlString(value.toString()) + "'";
    }

    /** 按 MySQL 字符串字面量规则转义反斜杠、单引号与控制字符。 */
    static String escapeSqlString(String input) {
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '\'' -> sb.append("\\'");
                case '\r' -> sb.append("\\r");
                case '\n' -> sb.append("\\n");
                case '\0' -> sb.append("\\0");
                case '\u001a' -> sb.append("\\Z");
                default -> sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static String quoteIdentifier(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    private static String sanitizeFileSegment(String raw) {
        String cleaned = raw.replaceAll("[^a-zA-Z0-9_-]", "_");
        return cleaned.isBlank() ? "database" : cleaned;
    }
}