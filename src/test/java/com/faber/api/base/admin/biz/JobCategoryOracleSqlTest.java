package com.faber.api.base.admin.biz;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.DriverManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobCategoryOracleSqlTest {
    @Test
    void shouldParseAndApplyCategoryUpgrade() throws Exception {
        var resource = new ClassPathResource("sql/fa-base/oracle/1.0.56_base_job_category.sql");
        assertEquals(1_000_056L, new SystemUpdateLogBiz().getSqlFileHeader(resource).getVer());
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:job_category_oracle;MODE=Oracle");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE base_job (id NUMBER(10) PRIMARY KEY)");
            ScriptUtils.executeSqlScript(connection, resource);
            try (var columns = connection.getMetaData().getColumns(null, null, "BASE_JOB", "CATEGORY_ID");
                 var indexes = connection.getMetaData().getIndexInfo(null, null, "BASE_JOB", false, false)) {
                assertTrue(columns.next());
                boolean found = false;
                while (indexes.next()) {
                    found |= "IDX_BASE_JOB_CATEGORY".equals(indexes.getString("INDEX_NAME"));
                }
                assertTrue(found);
            }
        }
    }
}
