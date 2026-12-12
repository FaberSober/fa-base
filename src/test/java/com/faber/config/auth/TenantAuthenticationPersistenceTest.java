package com.faber.config.auth;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.faber.api.base.tn.biz.AuthTenantQuery;
import com.faber.api.base.tn.entity.Tenant;
import com.faber.api.base.tn.entity.TenantUser;
import com.faber.api.base.tn.mapper.TenantMapper;
import com.faber.api.base.tn.mapper.TenantUserMapper;
import com.faber.core.config.redis.FaRedisCache;
import com.faber.core.config.redis.aspect.FaCacheAspect;
import com.faber.core.config.redis.interceptor.CacheInvalidationInterceptor;
import com.faber.core.constant.CommonConstants;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.auth.UserTokenException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TenantAuthenticationPersistenceTest {
    private final JdbcDataSource source = new JdbcDataSource();
    private final JdbcTemplate db = new JdbcTemplate(source);
    private final TenantContextResolver resolver = new TenantContextResolver();
    private TenantMapper tenants;
    private TenantUserMapper members;
    private RedissonClient redis;
    private String region;

    @BeforeEach
    void setup(TestInfo test) throws Exception {
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;QUERY_STATISTICS=TRUE");
        db.execute("create table tn_tenant(id varchar primary key, sort int, status boolean, deleted boolean, expire_time timestamp)");
        db.execute("""
                create table tn_tenant_user(id varchar primary key, tenant_id varchar, user_id varchar,
                    sort int, status boolean, deleted boolean, upd_time timestamp, upd_user varchar,
                    upd_name varchar, upd_host varchar)
                """);
        db.update("""
                insert into tn_tenant values ('a',1,true,false,null), ('b',2,true,false,timestamp '2099-01-01 00:00:00'),
                ('c',3,false,false,null), ('d',4,true,true,null), ('e',5,true,false,null)
                """);
        db.update("""
                insert into tn_tenant_user(id, tenant_id, user_id, sort, status, deleted) values ('ma','a','u',0,true,false), ('mb','b','u',2,true,false),
                ('mc','c','u',1,true,false), ('md','d','u',1,true,false), ('me','e','u',1,false,false),
                ('mf','e','v',1,true,true)
                """);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new MybatisConfiguration();
        Properties variables = new Properties();
        variables.setProperty("logicNotDeleted", "false");
        configuration.setVariables(variables);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/base/tn/TenantMapper.xml"),
                new ClassPathResource("mapper/base/tn/TenantUserMapper.xml"));
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        FaRedisCache caches = null;
        if (test.getTestMethod().orElseThrow().isAnnotationPresent(EnabledIfEnvironmentVariable.class)) {
            Config config = new Config();
            config.useSingleServer().setAddress(System.getenv("FA_TEST_REDIS_URL"))
                    .setPassword(System.getenv("FA_TEST_REDIS_PASSWORD")).setConnectionMinimumIdleSize(1);
            redis = Redisson.create(config);
            caches = new FaRedisCache(redis, "fa-test:" + UUID.randomUUID());
            region = caches.region(TenantMapper.AUTH_CACHE, false);
            factory.setPlugins(new CacheInvalidationInterceptor(caches));
        }
        var sessions = new SqlSessionTemplate(factory.getObject());
        tenants = sessions.getMapper(TenantMapper.class);
        members = sessions.getMapper(TenantUserMapper.class);
        AuthTenantQuery query = new AuthTenantQuery(tenants);
        if (caches != null) {
            var proxy = new AspectJProxyFactory(query);
            proxy.addAspect(new FaCacheAspect(caches));
            query = proxy.getProxy();
        }
        var settings = new FaSetting();
        var tenant = new FaSetting.Tenant();
        tenant.setEnabled(true);
        settings.setTenant(tenant);
        ReflectionTestUtils.setField(resolver, "faSetting", settings);
        ReflectionTestUtils.setField(resolver, "authTenantQuery", query);
    }

    @AfterEach
    void cleanup() {
        BaseContextHandler.remove();
        db.execute("shutdown");
        if (redis != null) {
            try {
                redis.getMapCache(region).delete();
            } finally {
                redis.shutdown();
            }
        }
    }

    private String resolve(String user, String requested) {
        var request = new MockHttpServletRequest();
        if (requested != null) request.addHeader(CommonConstants.FA_TN_TENANT_ID, requested);
        resolver.resolve(request, user);
        return TenantContext.getTenantId();
    }

    @Test
    void preservesOrderingAndFiltersDisabledAndDeletedRows() {
        assertEquals(List.of("b", "a"), tenants.selectAccess("u", false).stream().map(TenantMapper.Access::id).toList());
        assertEquals("b", resolve("u", null));
        assertEquals("a", resolve(CommonConstants.SUPER_ADMIN_ID, null));
        assertEquals("e", resolve(CommonConstants.SUPER_ADMIN_ID, "e"));
        assertThrows(UserTokenException.class, () -> resolve("v", "e"));
        assertThrows(UserTokenException.class, () -> resolve("u", "c"));
        assertThrows(UserTokenException.class, () -> resolve("u", "d"));
        assertThrows(UserTokenException.class, () -> resolve("u", "e"));
    }

    private int reads() {
        return db.queryForObject("""
                select coalesce(sum(execution_count),0) from information_schema.query_statistics
                where upper(sql_statement) like 'SELECT T.ID,%'
                """, Integer.class);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
    void hitsSkipSqlAndBothMappersInvalidateAccess() {
        assertEquals("b", resolve("u", null));
        assertEquals(1, reads());
        for (int i = 0; i < 10; i++) {
            assertEquals("a", resolve("u", "a"));
            assertEquals("b", resolve("u", null));
        }
        assertEquals(1, reads());
        assertThrows(UserTokenException.class, () -> resolve("v", "a"));
        assertEquals(2, reads());
        members.update(null, new UpdateWrapper<TenantUser>().eq("id", "ma").set("sort", 1));
        assertEquals("a", resolve("u", null));
        tenants.update(null, new UpdateWrapper<Tenant>().eq("id", "a").set("status", false));
        assertThrows(UserTokenException.class, () -> resolve("u", "a"));
        assertEquals("b", resolve("u", null));
        members.deleteById("mb");
        assertThrows(UserTokenException.class, () -> resolve("u", "b"));
        assertEquals(5, reads());

        String admin = CommonConstants.SUPER_ADMIN_ID;
        assertEquals("b", resolve(admin, null));
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        transaction.executeWithoutResult(status -> {
            tenants.update(null, new UpdateWrapper<Tenant>().eq("id", "b").set("status", false));
            assertEquals("e", resolve(admin, null));
            status.setRollbackOnly();
        });
        assertEquals("b", resolve(admin, null));
        transaction.executeWithoutResult(status ->
                tenants.update(null, new UpdateWrapper<Tenant>().eq("id", "b").set("expire_time", new java.sql.Timestamp(0))));
        assertEquals("e", resolve(admin, null));
        int before = reads();
        assertThrows(UserTokenException.class, () -> resolve(admin, "b"));
        assertEquals(before, reads());
    }
}
