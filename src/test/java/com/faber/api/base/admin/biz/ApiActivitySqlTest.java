package com.faber.api.base.admin.biz;

import com.faber.core.utils.SqlUtils;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;

import org.mockito.ArgumentCaptor;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApiActivitySqlTest {
    private FileSystemResource script(String db) {
        return new FileSystemResource("src/main/resources/sql/fa-base/" + db + "/1.0.59_base_stat_api_daily.sql");
    }

    @Test
    void upgradesContainNoAutomaticBackfill() throws Exception {
        var updates = new SystemUpdateLogBiz();
        for (String db : List.of("mysql", "postgre", "oracle", "dm8")) {
            var header = updates.getSqlFileHeader(script(db));
            assertEquals(1_000_059L, header.getVer());
            assertEquals(1, updates.loadAndValidateSqlHeaders("fa-base", db).stream()
                    .filter(h -> h.getVer().longValue() == header.getVer()).count());
            assertTrue(header.getSql().contains("ALTER TABLE base_log_api ADD tenant_id"));
            assertFalse(header.getSql().contains("INSERT INTO base_stat_api_daily"));
            Connection conn = mock(Connection.class);
            Statement statement = mock(Statement.class);
            when(conn.createStatement()).thenReturn(statement);
            SqlUtils.executeSql(conn, header.getSql());
            if ("mysql".equals(db)) {
                var calls = ArgumentCaptor.forClass(String.class);
                verify(statement, atLeastOnce()).execute(calls.capture());
                var statements = calls.getAllValues();
                assertTrue(statements.get(0).endsWith("DROP PROCEDURE IF EXISTS fa_1000059_patch_api_archives"));
                assertTrue(statements.get(1).startsWith("CREATE PROCEDURE fa_1000059_patch_api_archives()"));
                assertTrue(statements.get(1).endsWith("END LOOP;\nEND") || statements.get(1).endsWith("END LOOP;\r\nEND"));
                assertEquals("CALL fa_1000059_patch_api_archives()", statements.get(2));
                assertEquals("DROP PROCEDURE fa_1000059_patch_api_archives", statements.get(3));
                assertTrue(statements.get(4).startsWith("ALTER TABLE base_log_api ADD"));
                continue;
            }
            verify(statement).execute(argThat((String sql) -> sql.contains("base_log_api_")
                    && sql.contains("tenant_id") && sql.contains("END LOOP;")));
        }
    }

    @Test
    void mysqlOnlyAltersMissingArchiveColumns() throws Exception {
        String script = new SystemUpdateLogBiz().getSqlFileHeader(script("mysql")).getSql();
        String sql = script.substring(script.indexOf("SELECT MIN(t.table_name)"), script.indexOf(");", script.indexOf("SELECT MIN(t.table_name)")));
        try (Connection conn = DriverManager.getConnection("jdbc:h2:mem:public;MODE=MySQL;DATABASE_TO_LOWER=TRUE");
             Statement statement = conn.createStatement()) {
            statement.execute("CREATE TABLE base_log_api_2025_11(id int)");
            statement.execute("CREATE TABLE base_log_api_2025_12(id int)");
            statement.execute("INSERT INTO base_log_api_2025_12 VALUES (1)");
            statement.execute("CREATE TABLE base_log_api_2026_01(id int, tenant_id varchar(32))");
            statement.execute("CREATE TABLE base_log_api_2025_13(id int)");
            statement.execute("CREATE TABLE base_log_api_2025_12_backup(id int)");
            for (String month : List.of("2025_11", "2025_12")) {
                try (var rows = statement.executeQuery(sql)) {
                    assertTrue(rows.next());
                    assertEquals("base_log_api_" + month, rows.getString(1));
                }
                statement.execute("ALTER TABLE base_log_api_" + month + " ADD COLUMN tenant_id VARCHAR(32) NULL");
            }
            try (var rows = statement.executeQuery("SELECT tenant_id FROM base_log_api_2025_12 UNION ALL "
                    + "SELECT tenant_id FROM base_log_api_2025_11")) {
                assertTrue(rows.next());
                assertNull(rows.getString(1));
            }
            try (var rows = statement.executeQuery(sql)) {
                assertTrue(rows.next());
                assertNull(rows.getString(1));
            }
        }
    }
}
