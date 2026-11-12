package com.faber.api.base.admin.mapper;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class OracleMapperSqlTest {

    @Test
    void shouldLimitDefaultTenantLookupWithOracleRownum() throws Exception {
        String sql = mapperSql("mapper/base/tn/TenantMapper.xml",
                "com.faber.api.base.tn.mapper.TenantMapper.selectByCodeIgnoreLogic", "oracle");
        assertTrue(sql.contains("ROWNUM <= 1"));
        assertFalse(sql.contains("LIMIT"));
        assertTrue(sql.indexOf("ORDER BY id") < sql.indexOf("ROWNUM"));
    }

    @Test
    void shouldPreserveDefaultTenantLookupForMysqlAndPostgre() throws Exception {
        for (String databaseId : new String[]{"mysql", "postgre"}) {
            String sql = mapperSql("mapper/base/tn/TenantMapper.xml",
                    "com.faber.api.base.tn.mapper.TenantMapper.selectByCodeIgnoreLogic", databaseId);
            assertTrue(sql.contains("LIMIT 1"));
        }
    }

    @Test
    void shouldUseNumericDeletedValueForOracleMapperSql() throws Exception {
        assertSqlContains("mapper/base/rbac/RbacUserRoleMapper.xml",
                "com.faber.api.base.rbac.mapper.RbacUserRoleMapper.countByUserIdAndLinkUrl", "WHERE deleted = 0");
        assertSqlContains("mapper/base/admin/LogLoginMapper.xml",
                "com.faber.api.base.admin.mapper.LogLoginMapper.countByDay", "WHERE deleted = 0");
        assertSqlContains("mapper/base/admin/ConfigSceneMapper.xml",
                "com.faber.api.base.admin.mapper.ConfigSceneMapper.findMaxSort", "WHERE t.deleted = 0");
    }

    @Test
    void shouldResolveDeletedForAllSupportedDatabases() throws Exception {
        for (String databaseId : new String[]{"mysql", "postgre", "oracle"}) {
            String sql = mapperSql("mapper/base/admin/LogLoginMapper.xml",
                    "com.faber.api.base.admin.mapper.LogLoginMapper.countByDay", databaseId);
            assertTrue(sql.contains("WHERE deleted = " + ("postgre".equals(databaseId) ? "false" : "0")));
            assertFalse(sql.contains("${logicNotDeleted}"));
        }
    }

    private void assertSqlContains(String resourcePath, String statementId, String expected) throws Exception {
        assertTrue(mapperSql(resourcePath, statementId, "oracle").contains(expected));
    }

    private String mapperSql(String resourcePath, String statementId, String databaseId) throws Exception {
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setDatabaseId(databaseId);
        var variables = new java.util.Properties();
        variables.setProperty("logicNotDeleted", "postgre".equals(databaseId) ? "false" : "0");
        variables.setProperty("logicDeleted", "postgre".equals(databaseId) ? "true" : "1");
        configuration.setVariables(variables);
        try (InputStream input = new ClassPathResource(resourcePath).getInputStream()) {
            new XMLMapperBuilder(input, configuration, resourcePath, configuration.getSqlFragments()).parse();
        }
        return configuration.getMappedStatement(statementId).getBoundSql(Map.of()).getSql();
    }
}
