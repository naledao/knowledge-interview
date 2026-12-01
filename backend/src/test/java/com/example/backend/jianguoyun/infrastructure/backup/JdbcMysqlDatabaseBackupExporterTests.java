package com.example.backend.jianguoyun.infrastructure.backup;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.example.backend.jianguoyun.domain.model.DatabaseBackupSnapshot;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/** JDBC MySQL 数据库备份导出器单元测试：验证 SQL 导出格式与特殊字符转义。 */
class JdbcMysqlDatabaseBackupExporterTests {

    @Test
    void formatsSqlLiteralsSafely() {
        assertEquals("NULL", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral(null));
        assertEquals("1", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral(true));
        assertEquals("0", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral(false));
        assertEquals("42", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral(42));
        assertEquals("X'01ff'", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral(new byte[]{1, (byte) 0xff}));
        assertEquals("'a\\'b\\\\c\\nd'", JdbcMysqlDatabaseBackupExporter.formatSqlLiteral("a'b\\c\nd"));
    }

    @Test
    void exportsCreateTableAndInsertStatements() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        Statement dbStmt = mock(Statement.class);
        ResultSet dbRs = mock(ResultSet.class);
        PreparedStatement tablesPs = mock(PreparedStatement.class);
        ResultSet tablesRs = mock(ResultSet.class);
        Statement createStmt = mock(Statement.class);
        ResultSet createRs = mock(ResultSet.class);
        Statement dataStmt = mock(Statement.class);
        ResultSet dataRs = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);

        when(dataSource.getConnection()).thenReturn(conn);
        when(conn.createStatement()).thenReturn(dbStmt, createStmt, dataStmt);
        when(dbStmt.executeQuery("SELECT DATABASE()")).thenReturn(dbRs);
        when(dbRs.next()).thenReturn(true);
        when(dbRs.getString(1)).thenReturn("knowledge_interview");

        when(conn.prepareStatement(anyString())).thenReturn(tablesPs);
        when(tablesPs.executeQuery()).thenReturn(tablesRs);
        when(tablesRs.next()).thenReturn(true, false);
        when(tablesRs.getString(1)).thenReturn("knowledge_category");

        when(createStmt.executeQuery("SHOW CREATE TABLE `knowledge_category`")).thenReturn(createRs);
        when(createRs.next()).thenReturn(true);
        when(createRs.getString(2)).thenReturn("CREATE TABLE `knowledge_category` (`id` bigint NOT NULL, `name` varchar(64))");

        when(dataStmt.executeQuery("SELECT * FROM `knowledge_category`")).thenReturn(dataRs);
        when(dataRs.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(2);
        when(meta.getColumnName(1)).thenReturn("id");
        when(meta.getColumnName(2)).thenReturn("name");
        when(dataRs.next()).thenReturn(true, false);
        when(dataRs.getObject(1)).thenReturn(1L);
        when(dataRs.getObject(2)).thenReturn("Java's Core");

        JdbcMysqlDatabaseBackupExporter exporter = new JdbcMysqlDatabaseBackupExporter(dataSource);
        DatabaseBackupSnapshot snapshot = exporter.exportSqlSnapshot();

        String sql = new String(snapshot.sqlContent(), StandardCharsets.UTF_8);
        assertEquals("knowledge_interview", snapshot.databaseName());
        assertTrue(snapshot.fileName().startsWith("backup-knowledge_interview-"));
        assertTrue(snapshot.fileName().endsWith(".sql"));
        assertEquals(1, snapshot.tableCount());
        assertEquals(1L, snapshot.totalRows());
        assertTrue(sql.contains("SET FOREIGN_KEY_CHECKS = 0;"));
        assertTrue(sql.contains("DROP TABLE IF EXISTS `knowledge_category`;"));
        assertTrue(sql.contains("INSERT INTO `knowledge_category` (`id`, `name`) VALUES (1, 'Java\\'s Core');"));
        assertTrue(sql.contains("SET FOREIGN_KEY_CHECKS = 1;"));
    }
}