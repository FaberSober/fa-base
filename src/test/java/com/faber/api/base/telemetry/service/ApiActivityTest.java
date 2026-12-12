package com.faber.api.base.telemetry.service;

import com.alibaba.excel.EasyExcel;
import com.faber.api.base.telemetry.entity.StatApiDaily;
import java.io.ByteArrayOutputStream;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.api.base.admin.mapper.LogApiMapper;
import java.util.List;
import com.faber.core.constant.FaSetting;
import com.faber.api.base.telemetry.biz.StatApiDailyBiz;
import com.faber.api.base.telemetry.mapper.StatApiDailyMapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import com.faber.core.utils.SqlUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDate;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class ApiActivityTest {
    @Test void aggregateAndQuery() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:api_activity;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=LEVEL");
        JdbcTemplate db = new JdbcTemplate(ds);
        db.execute("CREATE TABLE base_job(clazz_path varchar(128), cron varchar(64))");
        db.execute("INSERT INTO base_job VALUES ('com.faber.api.base.admin.jobs.JobLogArchive','0 0 0 1 * ?'),"
                + "('com.faber.api.base.admin.jobs.JobLogArchive','0 0 3 1 * ?'),('other','0 0 0 1 * ?')");
        db.execute("CREATE TABLE base_log_archive(log_type varchar(32), archive_month varchar(7))");
        db.execute("CREATE TABLE base_user(id varchar(32), name varchar(32))");
        db.execute("CREATE TABLE base_log_api(crt_time timestamp, crt_user varchar(32), duration bigint, ret_status int)");
        db.execute("CREATE TABLE base_rbac_menu(id bigint primary key,parent_id bigint,scope int,name varchar(100),sort int,level int,icon varchar(100),status int,link_type int,link_url varchar(255),crt_time timestamp,crt_user varchar(32),crt_name varchar(50),crt_host varchar(50),deleted int)");
        db.execute("CREATE TABLE base_rbac_role_menu(role_id bigint,menu_id bigint,half_checked int,crt_time timestamp,crt_user varchar(32),crt_name varchar(50),crt_host varchar(50),deleted int)");
        db.execute("INSERT INTO base_rbac_role_menu(role_id,deleted) VALUES(1,0)");
        // H2 不支持 MySQL 存储过程，归档补列和脚本分句由 ApiActivitySqlTest 单独验证。
        String sql = SqlUtils.readSqlScript(new ClassPathResource("sql/fa-base/mysql/1.0.59_base_stat_api_daily.sql"));
        try (var conn = ds.getConnection()) {
            SqlUtils.executeSql(conn, sql.substring(sql.indexOf("ALTER TABLE base_log_api ADD")));
        }
        assertEquals(List.of("0 0 0 1 * ?", "0 0 1 1 * ?", "0 0 3 1 * ?"),
                db.queryForList("SELECT cron FROM base_job ORDER BY cron", String.class));
        db.execute("INSERT INTO base_log_api(crt_time,crt_user,tenant_id,duration,ret_status) VALUES ('2026-01-01','u','a',50,500),('2026-01-01','u','a',10,401),('2026-01-01','u','b',30,200),('2026-01-01',null,'a',20,200),('2026-01-02','u','a',0,200)");
        db.execute("INSERT INTO base_log_api(crt_time,crt_user,tenant_id,duration,ret_status) VALUES "
                + "('2025-12-31','u',null,5,200),('2026-01-02','u','~',10,200)");
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setMapperLocations(new ClassPathResource("mapper/base/telemetry/StatApiDailyMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        var daily = new StatApiDailyBiz(new TransactionTemplate(new DataSourceTransactionManager(ds)));
        ReflectionTestUtils.setField(daily, "baseMapper", session.getMapper(StatApiDailyMapper.class));
        var day = LocalDate.of(2026,1,1);
        assertTrue(daily.replaceDay(day, null));
        assertTrue(daily.replaceDay(day, null));
        var records = daily.getBaseMapper().selectList(null);
        assertEquals(3, records.size());
        assertNotNull(records.get(0).getCrtTime());
        assertNotNull(records.get(0).getUpdTime());
        var output = new ByteArrayOutputStream();
        EasyExcel.write(output, StatApiDaily.class).sheet().doWrite(records);
        assertTrue(output.size() > 0);
        assertFalse(daily.replaceDay(day.minusDays(1), null));
        assertTrue(daily.replaceDay(day.plusDays(1), null));
        assertEquals(2L, db.queryForObject("SELECT SUM(total_count) FROM base_stat_api_daily WHERE stat_date='2026-01-02'", Long.class));
        var settings = mock(FaSetting.class);
        var service = new ApiActivityQueryService(daily, settings);
        assertEquals(4, service.report(day, day, null, true).days().get(0).total());
        when(settings.isTenantEnabled()).thenReturn(true);
        BaseContextHandler.setUserId("u");
        TenantContext.setTenantId("a");
        try {
            var report = service.report(day,day,null,true);
            assertEquals(1, report.users());
            assertEquals(3, report.days().get(0).total());
            assertEquals(1, report.days().get(0).errors());
            assertEquals(2, report.ranking().get(0).total());
            assertEquals(60, service.report(day,day,"u",false).days().get(0).duration());
            assertEquals(0, service.report(day, day, "absent", false).days().get(0).total());
            assertTrue(daily.replaceDay(day, "a"));
            TenantContext.setTenantId("b");
            assertEquals(1, service.report(day, day, null, false).days().get(0).total());
            TenantContext.setTenantId("a");
            db.execute("INSERT INTO base_log_archive VALUES ('API', '2026-01')");
            db.execute("DELETE FROM base_log_api WHERE ret_status = 500");
            assertFalse(daily.replaceDay(day, null));
            assertEquals(3, service.report(day, day, null, false).days().get(0).total());
            db.execute("DELETE FROM base_log_archive");
            db.execute("DELETE FROM base_log_api");
            assertFalse(daily.replaceDay(day, null));
            assertEquals(3, service.report(day,day,null,false).days().get(0).total());
            assertTrue(service.report(day.minusDays(1),day.minusDays(1),"u",false).days().isEmpty());
        } finally {
            TenantContext.clear();
            BaseContextHandler.setUserId(null);
        }
    }

    @Test
    void queryUpgradedArchivesWithoutVersionLookup() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:api_archive;MODE=MySQL;DB_CLOSE_DELAY=-1");
        var db = new JdbcTemplate(ds);
        db.execute("""
                CREATE TABLE base_log_api_2025_12(id bigint, biz int, opr int, opr_remark int, crud int,
                    url int, method int, agent int, os int, browser int, version int, fa_from int, version_code int,
                    version_name int, mobile int, duration int, pro int, city int, addr int, headers int, request int,
                    req_size int, response int, ret_size int, ret_status int, remark int, crt_time timestamp,
                    crt_user int, crt_name int, crt_host int)
                """);
        db.execute("CREATE TABLE base_log_api AS SELECT * FROM base_log_api_2025_12");
        db.execute("ALTER TABLE base_log_api ADD tenant_id varchar(32)");
        db.execute("ALTER TABLE base_log_api_2025_12 ADD tenant_id varchar(32)");
        db.execute("CREATE TABLE base_log_api_2026_01 AS SELECT * FROM base_log_api");
        db.execute("INSERT INTO base_log_api_2025_12(id) VALUES(1)");
        db.execute("INSERT INTO base_log_api_2026_01(id, tenant_id) VALUES(2, 'a')");
        db.execute("INSERT INTO base_log_api(id, tenant_id) VALUES(3, 'b')");
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setMapperLocations(new ClassPathResource("mapper/base/admin/LogApiMapper.xml"));
        var logs = new SqlSessionTemplate(factory.getObject()).getMapper(LogApiMapper.class);
        var tables = List.of("base_log_api_2025_12", "base_log_api_2026_01", "base_log_api");
        var rows = logs.selectPageFromTables(new Page<>(), tables, new QueryWrapper<LogApi>().orderByAsc("id")).getRecords();
        assertEquals(3, rows.size());
        assertNull(rows.get(0).getTenantId());
        assertEquals("a", rows.get(1).getTenantId());
        assertEquals("b", rows.get(2).getTenantId());
        var scoped = new QueryWrapper<LogApi>().eq("tenant_id", "a");
        var selected = logs.selectPageFromTables(new Page<>(), tables, scoped).getRecords();
        assertEquals(1, selected.size());
        assertEquals(2L, selected.get(0).getId());
    }
}
