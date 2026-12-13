package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.vo.dto.FaSqlHeader;
import com.faber.api.base.FaBaseDbInit;
import com.faber.core.utils.SqlUtils;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemUpdateLogBizHeaderTest {

    @Test
    void menuIconConfigMigrationHasAUniqueVersionInEveryDialect() throws Exception {
        var parser = new SystemUpdateLogBiz();
        for (String dialect : new String[]{"mysql", "postgre", "oracle", "dm8"}) {
            var headers = parser.loadAndValidateSqlHeaders("fa-base", dialect);
            var matches = headers.stream().filter(header -> header.getVer() == 1_000_058L).toList();
            assertEquals(1, matches.size(), dialect);
            assertEquals("1.0.58_base_rbac_menu_icon_config.sql", matches.get(0).getFileName(), dialect);
            String sql = matches.get(0).getSql().replace("\"", "").replace("`", "");
            String type = switch (dialect) {
                case "mysql" -> "JSON";
                case "postgre" -> "jsonb";
                default -> "CLOB";
            };
            assertTrue(sql.contains("icon_config " + type), dialect);
            assertFalse(sql.contains("icon_svg"), dialect);
        }
    }

    private final SystemUpdateLogBiz systemUpdateLogBiz = new SystemUpdateLogBiz();

    @Test
    void shouldChecksumExpandedSqlAndDetectFragmentChanges(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var entry = directory.resolve("1.0.0_include.sql");
        java.nio.file.Files.writeString(entry, "-- ------------------------- info -------------------------\n"
                + "-- @@ver: 1_000_000\n-- @@info: include test\n"
                + "-- ------------------------- info -------------------------\n@@part.sql\n");
        var part = directory.resolve("part.sql");
        java.nio.file.Files.writeString(part, "SELECT 1 FROM dual;");
        var resource = new org.springframework.core.io.FileSystemResource(entry);
        var before = systemUpdateLogBiz.getSqlFileHeader(resource);
        assertTrue(before.getSql().contains("SELECT 1 FROM dual;"));
        assertFalse(before.getSql().contains("@@part.sql"));
        java.nio.file.Files.writeString(part, "SELECT 2 FROM dual;");
        var after = systemUpdateLogBiz.getSqlFileHeader(resource);
        org.junit.jupiter.api.Assertions.assertNotEquals(before.getChecksum(), after.getChecksum());
        assertEquals(before.getVer(), after.getVer());
    }

    @Test
    void shouldParseValidHeader() throws Exception {
        Resource resource = sqlResource(
                "1.0.27_test.sql",
                """
                        -- ------------------------- info -------------------------
                        -- @@ver: 1_000_027
                        -- @@info: 测试升级
                        -- ------------------------- info -------------------------

                        SELECT 1;
                        """
        );

        FaSqlHeader header = systemUpdateLogBiz.getSqlFileHeader(resource);

        assertEquals(1_000_027L, header.getVer());
        assertEquals("V1.0.27", header.getVerNo());
        assertEquals("测试升级", header.getInfo());
        assertEquals("1.0.27_test.sql", header.getFileName());
        assertEquals(64, header.getChecksum().length());
    }

    @Test
    void shouldRejectMissingHeaderSplitter() {
        Resource resource = sqlResource("1.0.27_test.sql", "-- @@ver: 1_000_027\nSELECT 1;");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> systemUpdateLogBiz.getSqlFileHeader(resource)
        );

        assertTrue(exception.getMessage().contains("分隔线必须且只能出现两次"));
    }

    @Test
    void shouldRejectFilenameVersionMismatch() {
        Resource resource = sqlResource(
                "1.0.28_test.sql",
                """
                        -- ------------------------- info -------------------------
                        -- @@ver: 1_000_027
                        -- @@info: 测试升级
                        -- ------------------------- info -------------------------

                        SELECT 1;
                        """
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> systemUpdateLogBiz.getSqlFileHeader(resource)
        );

        assertTrue(exception.getMessage().contains("文件名版本与@@ver不一致"));
    }

    @Test
    void shouldCleanDuplicateLogsBeforeCreatingUniqueIndex() throws Exception {
        Resource resource = new ClassPathResource("sql/fa-base/mysql/1.0.27_base_system_update_log.sql");
        String sql;
        try (var inputStream = resource.getInputStream()) {
            sql = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        int duplicateCleanupIndex = sql.indexOf("DELETE duplicate_log");
        int uniqueIndexCreationIndex = sql.indexOf("ADD UNIQUE KEY");

        assertTrue(duplicateCleanupIndex >= 0, "迁移脚本必须先清理历史重复日志");
        assertTrue(uniqueIndexCreationIndex > duplicateCleanupIndex, "唯一索引必须在历史数据去重后创建");
    }

    @Test
    void shouldAddPortalAdminEnabledColumnIdempotentlyForPostgreSql() throws Exception {
        Resource resource = new ClassPathResource("sql/fa-base/postgre/1.0.26_base_portal_mvp_ddl.sql");
        String sql;
        try (var inputStream = resource.getInputStream()) {
            sql = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertTrue(sql.contains("ADD COLUMN IF NOT EXISTS \"admin_enabled\""));
    }

    @Test
    void shouldUseBooleanForPostgreSqlLogMobileColumns() throws Exception {
        Resource resource = new ClassPathResource("sql/fa-base/postgre/1.0.0_base_ddl.sql");
        String sql;
        try (var inputStream = resource.getInputStream()) {
            sql = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertEquals(2, sql.split("\\\"mobile\\\" boolean DEFAULT NULL", -1).length - 1);
        assertTrue(sql.contains("\"is_read\" boolean NOT NULL DEFAULT false"));
    }

    @Test
    void shouldResolveSupportedDatabaseTypes() {
        assertEquals("mysql", SystemUpdateLogBiz.resolveDatabaseType("MySQL"));
        assertEquals("postgre", SystemUpdateLogBiz.resolveDatabaseType("PostgreSQL"));
        assertEquals("oracle", SystemUpdateLogBiz.resolveDatabaseType("Oracle"));
        assertEquals("dm8", SystemUpdateLogBiz.resolveDatabaseType("DM DBMS"));
        assertEquals("dm8", SystemUpdateLogBiz.resolveDatabaseType("DM8"));
    }

    @Test
    void shouldUseDmColumnDefinitionOrder() throws Exception {
        Resource resource = new ClassPathResource("sql/fa-base/dm8/1.0.10_base_ddl.sql");
        String sql;
        try (var inputStream = resource.getInputStream()) {
            sql = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertTrue(sql.contains("IDENTITY(1,1) NOT NULL"));
        assertFalse(sql.contains("NOT NULL DEFAULT"));
        assertFalse(sql.contains("END; NOT NULL"));
    }

    @Test
    void shouldRejectDmDatabaseWithoutHistoricalBaselineBeforeExecutingUpgrades() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT 1 FROM base_system_update_log WHERE 1 = 0")).thenReturn(statement);
        when(statement.executeQuery()).thenThrow(new SQLException("无效的表或视图名", "22000", -2106));
        systemUpdateLogBiz.dataSource = dataSource;

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ReflectionTestUtils.invokeMethod(systemUpdateLogBiz, "initOneBuzz", new FaBaseDbInit(), "dm8", false, false));
        assertTrue(exception.getMessage().contains("至少完成 V1.0.9"));
    }

    @Test
    void shouldRejectUnsupportedDatabaseType() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> SystemUpdateLogBiz.resolveDatabaseType("SQLite")
        );

        assertTrue(exception.getMessage().contains("不支持的数据库类型"));
    }

    @Test
    void shouldLoadSqlFromDatabaseTypeDirectory() throws Exception {
        var mysql = systemUpdateLogBiz.loadAndValidateSqlHeaders("fa-base", "mysql");
        var postgre = systemUpdateLogBiz.loadAndValidateSqlHeaders("fa-base", "postgre");
        var dm = systemUpdateLogBiz.loadAndValidateSqlHeaders("fa-base", "dm8");
        var oracle = systemUpdateLogBiz.loadAndValidateSqlHeaders("fa-base", "oracle");
        assertFalse(mysql.isEmpty());
        assertEquals(mysql.stream().map(FaSqlHeader::getVer).toList(), postgre.stream().map(FaSqlHeader::getVer).toList());
        assertEquals(mysql.stream().filter(h -> h.getVer() >= 1_000_010L).map(FaSqlHeader::getVer).toList(),
                dm.stream().map(FaSqlHeader::getVer).toList());
        assertEquals(mysql.stream().map(FaSqlHeader::getVer).toList(), oracle.stream().map(FaSqlHeader::getVer).toList());
    }

    @Test
    void shouldReturnEmptyWhenDatabaseTypeDirectoryIsMissing() throws Exception {
        assertTrue(systemUpdateLogBiz.loadAndValidateSqlHeaders("fa-base", "unsupported").isEmpty());
    }

    @Test
    void shouldExecuteOracleBootstrapMigrationWithoutSplittingPlSqlBlock() throws Exception {
        FaSqlHeader header = systemUpdateLogBiz.getSqlFileHeader(new ClassPathResource(
                "sql/fa-base/oracle/1.0.47_base_system_bootstrap_state.sql"));
        assertEquals(1_000_047L, header.getVer());
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);

        SqlUtils.executeSql(connection, header.getSql());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, times(6)).execute(sql.capture());
        String createTable = sql.getAllValues().get(0);
        assertTrue(createTable.contains("CREATE TABLE base_system_bootstrap_state"));
        assertTrue(createTable.contains("IF SQLCODE != -955"));
        assertTrue(createTable.trim().endsWith("END;"));
        assertTrue(sql.getAllValues().get(4).contains("'admin_role_menu'"));
        assertTrue(sql.getAllValues().get(5).contains("'default_tenant_access'"));
    }

    private Resource sqlResource(String fileName, String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return fileName;
            }
        };
    }

}
