package com.faber.config.auth;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.faber.core.config.redis.FaRedisCache;
import com.faber.core.config.redis.aspect.FaCacheAspect;
import com.faber.core.config.redis.interceptor.CacheInvalidationInterceptor;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Properties;
import java.util.UUID;

import com.faber.api.base.rbac.biz.AuthPermissionQuery;
import com.faber.api.base.rbac.mapper.RbacMenuMapper;
import com.faber.api.base.rbac.mapper.RbacRoleMapper;
import com.faber.api.base.rbac.mapper.RbacRoleMenuMapper;
import com.faber.api.base.rbac.mapper.RbacUserRoleMapper;
import com.faber.api.base.tn.mapper.TenantPermissionMapper;

import com.faber.api.base.rbac.entity.RbacMenu;
import com.faber.api.base.rbac.entity.RbacRole;
import com.faber.api.base.rbac.entity.RbacRoleMenu;
import com.faber.api.base.rbac.entity.RbacUserRole;
import com.faber.api.base.tn.entity.TenantPermission;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
class PermissionCacheTest {
    private final JdbcDataSource source = new JdbcDataSource();
    private final JdbcTemplate db = new JdbcTemplate(source);
    private RedissonClient redis;
    private String region;
    private SqlSessionTemplate sessions;
    private AuthPermissionQuery query;

    @BeforeEach
    void setup() throws Exception {
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;QUERY_STATISTICS=TRUE");
        db.execute("create table base_rbac_menu(id int, status boolean, link_url varchar, tenant_required boolean, deleted boolean)");
        db.execute("create table base_rbac_role(id int, type int, tenant_id varchar, status boolean, deleted boolean)");
        db.execute("create table base_rbac_user_role(user_id varchar, role_id int, deleted boolean)");
        db.execute("create table base_rbac_role_menu(role_id int, menu_id int, deleted boolean)");
        db.execute("create table tn_tenant_permission(tenant_id varchar, menu_id int, deleted boolean)");
        db.update("insert into base_rbac_menu values(1,true,'/read',false,false)");
        db.update("insert into base_rbac_role values(2,3,'a',true,false)");
        db.update("insert into base_rbac_user_role values('u',2,false)");
        db.update("insert into base_rbac_role_menu values(2,1,false)");
        db.update("insert into tn_tenant_permission values('a',1,false)");
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new MybatisConfiguration();
        Properties variables = new Properties();
        variables.setProperty("logicNotDeleted", "false");
        configuration.setVariables(variables);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/base/rbac/RbacUserRoleMapper.xml"));
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        Config config = new Config();
        config.useSingleServer().setAddress(System.getenv("FA_TEST_REDIS_URL"))
                .setPassword(System.getenv("FA_TEST_REDIS_PASSWORD")).setConnectionMinimumIdleSize(1);
        redis = Redisson.create(config);
        var caches = new FaRedisCache(redis, "fa-test:" + UUID.randomUUID());
        region = caches.region(RbacMenuMapper.PERMISSION_CACHE, false);
        factory.setPlugins(new CacheInvalidationInterceptor(caches));
        sessions = new SqlSessionTemplate(factory.getObject());
        configuration.addMapper(RbacRoleMapper.class);
        configuration.addMapper(RbacMenuMapper.class);
        configuration.addMapper(RbacRoleMenuMapper.class);
        configuration.addMapper(TenantPermissionMapper.class);
        var proxy = new AspectJProxyFactory(new AuthPermissionQuery(sessions.getMapper(RbacUserRoleMapper.class)));
        proxy.addAspect(new FaCacheAspect(caches));
        query = proxy.getProxy();
    }

    @AfterEach
    void cleanup() {
        db.execute("shutdown");
        if (redis == null) return;
        try {
            redis.getMapCache(region).delete();
        } finally {
            redis.shutdown();
        }
    }

    @Test
    void cachesGrantsAndDenialsByTenantUserAndTarget() {
        for (int i = 0; i < 2; i++) {
            assertTrue(query.granted("u", "/read", "a"));
            assertFalse(query.granted("u", "/read", "b"));
            assertFalse(query.granted("v", "/read", "a"));
            assertFalse(query.granted("u", "/write", "a"));
            assertTrue(query.granted("u", "/read", null));
        }
        assertEquals(5L, db.queryForObject("""
                select sum(execution_count) from information_schema.query_statistics
                where upper(sql_statement) like 'SELECT COUNT(0)%FROM BASE_RBAC_MENU%'
                """, Long.class));
    }

    @Test
    void invalidatesEveryPermissionSource() {
        assertTrue(query.granted("u", "/read", "a"));
        var menu = sessions.getMapper(RbacMenuMapper.class);
        menu.update(null, new UpdateWrapper<RbacMenu>().eq("id", 1).set("status", false));
        assertFalse(query.granted("u", "/read", "a"));
        menu.update(null, new UpdateWrapper<RbacMenu>().eq("id", 1).set("status", true));
        assertTrue(query.granted("u", "/read", "a"));
        var roles = sessions.getMapper(RbacRoleMapper.class);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            roles.update(null, new UpdateWrapper<RbacRole>().eq("id", 2).set("status", false));
            assertFalse(query.granted("u", "/read", "a"));
            tx.setRollbackOnly();
        });
        assertTrue(query.granted("u", "/read", "a"));
        sessions.getMapper(TenantPermissionMapper.class).delete(new UpdateWrapper<TenantPermission>().eq("menu_id", 1));
        assertFalse(query.granted("u", "/read", "a"));
        assertTrue(query.granted("u", "/read", null));
        sessions.getMapper(RbacRoleMenuMapper.class).delete(new UpdateWrapper<RbacRoleMenu>().eq("role_id", 2));
        assertFalse(query.granted("u", "/read", null));
    }

    @Test
    void revokingMembershipRemovesGrant() {
        assertTrue(query.granted("u", "/read", "a"));
        sessions.getMapper(RbacUserRoleMapper.class).delete(new UpdateWrapper<RbacUserRole>().eq("user_id", "u"));
        assertFalse(query.granted("u", "/read", "a"));
    }
}
