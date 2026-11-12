package com.faber.api.base.admin.biz;

import com.faber.core.utils.SqlUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.sql.Connection;
import java.sql.Statement;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OracleMigrationSqlTest {

    @ParameterizedTest
    @CsvSource({"41,25", "42,2", "43,7", "44,2", "45,3", "46,3", "47,6",
            "48,20", "49,9", "50,3", "51,4", "52,4", "53,36", "54,54", "55,2"})
    void shouldPreserveOracleStatementsAndUseOracleDialect(int version, int statementCount) throws Exception {
        var header = new SystemUpdateLogBiz().loadAndValidateSqlHeaders("fa-base", "oracle").stream()
                .filter(item -> item.getVer() == 1_000_000L + version).findFirst().orElseThrow();
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);

        SqlUtils.executeSql(connection, header.getSql());

        if (version == 53) {
            assertFalse(header.getSql().toUpperCase().contains("FETCH FIRST"));
            assertEquals(4, header.getSql().split("DENSE_RANK FIRST", -1).length - 1);
        }

        if (version == 54) {
            assertFalse(header.getSql().contains("AS IDENTITY"));
            assertEquals(2, header.getSql().split("CREATE SEQUENCE", -1).length - 1);
            assertEquals(2, header.getSql().split("CREATE OR REPLACE TRIGGER", -1).length - 1);
        }

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, times(statementCount)).execute(sql.capture());
        Pattern unsupported = Pattern.compile("(?i)\\b(boolean|LIMIT|AUTO_INCREMENT|ENGINE)\\b|`|ON CONFLICT|IF NOT EXISTS");
        Pattern objectName = Pattern.compile("(?i)(?:CREATE (?:UNIQUE )?(?:TABLE|INDEX|SEQUENCE)|CREATE OR REPLACE TRIGGER|CONSTRAINT)\\s+(\\w+)");
        for (String part : sql.getAllValues()) {
            assertFalse(unsupported.matcher(part).find(), part);
            assertFalse(part.stripLeading().startsWith("/"), part);
            if (part.startsWith("BEGIN") || part.startsWith("CREATE OR REPLACE TRIGGER")) {
                assertTrue(part.trim().endsWith("END;"), part);
                assertTrue(part.contains("EXECUTE IMMEDIATE") || part.contains("NEXTVAL"), part);
            }
            var matcher = objectName.matcher(part);
            while (matcher.find()) {
                assertTrue(matcher.group(1).length() <= 30, matcher.group(1));
            }
        }
    }
}
