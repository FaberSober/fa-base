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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Properties;
import java.util.UUID;

import com.faber.api.base.admin.biz.AuthDeviceQuery;
import com.faber.api.base.admin.biz.UserDeviceBiz;
import com.faber.api.base.admin.entity.UserDevice;
import com.faber.api.base.admin.mapper.UserDeviceMapper;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.auth.UserTokenException;

import static org.junit.jupiter.api.Assertions.*;

class DeviceAuthenticationPersistenceTest {
    private final JdbcDataSource source = new JdbcDataSource();
    private final JdbcTemplate db = new JdbcTemplate(source);
    private final String prefix = "fa-test:" + UUID.randomUUID();
    private UserDeviceMapper mapper;
    private AuthDeviceQuery query;
    private RedissonClient redis;
    private String region;

    @BeforeEach
    void setup(TestInfo test) throws Exception {
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;QUERY_STATISTICS=TRUE");
        db.execute("""
                create table base_user_device(id int primary key, user_id varchar, client_type varchar,
                    device_id varchar, enable boolean, trust_revoked_at timestamp, last_online_time timestamp,
                    deleted boolean, upd_time timestamp, upd_user varchar, upd_name varchar, upd_host varchar)
                """);
        db.update("""
                insert into base_user_device(id,user_id,client_type,device_id,enable,deleted) values
                (1,'u',null,'x',true,false),(2,'u','MOBILE','x',true,false),(3,'v','MOBILE','x',true,false)
                """);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new MybatisConfiguration();
        Properties variables = new Properties();
        variables.setProperty("logicNotDeleted", "false");
        configuration.setVariables(variables);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/base/admin/UserDeviceMapper.xml"));
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        FaRedisCache caches = null;
        if (test.getTestMethod().orElseThrow().isAnnotationPresent(EnabledIfEnvironmentVariable.class)) {
            Config config = new Config();
            config.useSingleServer().setAddress(System.getenv("FA_TEST_REDIS_URL"))
                    .setPassword(System.getenv("FA_TEST_REDIS_PASSWORD")).setConnectionMinimumIdleSize(1);
            redis = Redisson.create(config);
            caches = new FaRedisCache(redis, prefix);
            region = caches.region(UserDeviceMapper.AUTH_CACHE, false);
            factory.setPlugins(new CacheInvalidationInterceptor(caches));
        }
        var sessions = new SqlSessionTemplate(factory.getObject());
        mapper = sessions.getMapper(UserDeviceMapper.class);
        query = new AuthDeviceQuery(mapper);
        if (caches != null) {
            var proxy = new AspectJProxyFactory(query);
            proxy.addAspect(new FaCacheAspect(caches));
            query = proxy.getProxy();
        }
    }

    @AfterEach
    void cleanup() {
        db.execute("shutdown");
        if (redis != null) {
            try {
                redis.getMapCache(region).delete();
                redis.getBucket(prefix + ":auth:device:online:1").delete();
            } finally {
                redis.shutdown();
            }
        }
    }

    @Test
    void rejectsDuplicateRegistrations() {
        db.update("insert into base_user_device(id,user_id,client_type,device_id,deleted) values (4,'u',null,'x',false),(5,'u','MOBILE','x',false)");
        assertThrows(BuzzException.class, () -> query.legacy("x"));
        assertThrows(UserTokenException.class, () -> query.mobile("u", "x"));
    }

    private long executions(String pattern) {
        return db.queryForObject("""
                select coalesce(sum(execution_count),0) from information_schema.query_statistics
                where upper(sql_statement) like ?
                """, Long.class, pattern);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
    void hitsSkipSqlAndDeviceWritesInvalidate() {
        var biz = new UserDeviceBiz();
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);
        ReflectionTestUtils.setField(biz, "redisson", redis);
        ReflectionTestUtils.setField(biz, "redisPrefix", prefix);
        ReflectionTestUtils.setField(biz, "touchIntervalSeconds", 30L);
        for (int i = 0; i < 2; i++) {
            assertTrue(query.legacy("x").enabled());
            biz.updateLastOnlineTime(1);
            assertEquals(2, query.mobile("u", "x").id());
            assertEquals(3, query.mobile("v", "x").id());
        }
        assertEquals(3, executions("SELECT%FROM BASE_USER_DEVICE%"));
        assertEquals(1, executions("UPDATE BASE_USER_DEVICE SET LAST_ONLINE_TIME%"));
        mapper.update(null, new UpdateWrapper<UserDevice>().eq("id", 1).set("enable", false));
        assertFalse(query.legacy("x").enabled());
        assertFalse(query.mobile("u", "x").revoked());
        mapper.update(null, new UpdateWrapper<UserDevice>().eq("id", 2).set("trust_revoked_at", new java.util.Date()));
        assertTrue(query.mobile("u", "x").revoked());
        assertFalse(query.mobile("v", "x").revoked());
        mapper.delete(new UpdateWrapper<UserDevice>().eq("id", 2));
        assertNull(query.mobile("u", "x"));
    }
}
