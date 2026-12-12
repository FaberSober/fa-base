package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.faber.api.base.admin.entity.User;
import com.faber.api.base.admin.mapper.UserMapper;
import com.faber.core.context.BaseContextHandler;
import cn.dev33.satoken.stp.StpUtil;
import com.faber.config.auth.OnlineUserTracker;
import com.faber.config.auth.TenantContextResolver;
import com.faber.config.interceptor.UserAuthRestInterceptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.faber.core.config.redis.FaRedisCache;
import com.faber.core.config.redis.interceptor.CacheInvalidationInterceptor;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import com.faber.core.config.redis.aspect.FaCacheAspect;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.TestInfo;
import org.redisson.client.RedisException;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Timestamp;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserAuthenticationPersistenceTest {

    private final UserBiz users = new UserBiz();
    private JdbcTemplate jdbc;
    private UserMapper mapper;
    private RedissonClient redis;
    private final RedissonClient unavailable = mock(RedissonClient.class);
    private FaRedisCache caches;
    private final String prefix = "fa-test:" + UUID.randomUUID();
    private final SqlCount sql = new SqlCount();

    @Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
            args = {java.sql.Connection.class, Integer.class}))
    static class SqlCount implements Interceptor {
        final AtomicInteger selects = new AtomicInteger();
        final AtomicInteger updates = new AtomicInteger();

        public Object intercept(Invocation invocation) throws Throwable {
            String statement = ((StatementHandler) invocation.getTarget()).getBoundSql().getSql()
                    .stripLeading().toLowerCase(java.util.Locale.ROOT);
            if (statement.startsWith("select")) selects.incrementAndGet();
            if (statement.startsWith("update")) updates.incrementAndGet();
            return invocation.proceed();
        }
    }

    @BeforeEach
    void setUp(TestInfo test) throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                create table base_user (id varchar primary key, deleted boolean default false,
                    username varchar, name varchar, status boolean, admin_enabled boolean, last_online_time timestamp,
                    upd_time timestamp, upd_user varchar, upd_name varchar, upd_host varchar)
                """);
        jdbc.update("insert into base_user(id) values ('a'), ('b')");
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new MybatisConfiguration();
        var variables = new java.util.Properties();
        variables.setProperty("logicNotDeleted", "false");
        configuration.setVariables(variables);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/base/admin/UserMapper.xml"));
        if (test.getTestMethod().orElseThrow().isAnnotationPresent(EnabledIfEnvironmentVariable.class)) {
            var config = new Config();
            config.useSingleServer().setAddress(System.getenv("FA_TEST_REDIS_URL"))
                    .setPassword(System.getenv("FA_TEST_REDIS_PASSWORD")).setConnectionMinimumIdleSize(1);
            redis = Redisson.create(config);
        } else {
            when(unavailable.getMapCache(anyString())).thenThrow(new RedisException("offline"));
            when(unavailable.getBucket(anyString())).thenThrow(new RedisException("offline"));
        }
        RedissonClient client = redis == null ? unavailable : redis;
        caches = new FaRedisCache(client, prefix);
        ReflectionTestUtils.setField(users, "redisson", client);
        ReflectionTestUtils.setField(users, "redisPrefix", prefix);
        factory.setPlugins(new CacheInvalidationInterceptor(caches), sql);
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        var sessions = new SqlSessionTemplate(factory.getObject());
        mapper = sessions.getMapper(UserMapper.class);
        var proxy = new AspectJProxyFactory(new AuthUserQuery(mapper));
        proxy.addAspect(new FaCacheAspect(caches));
        ReflectionTestUtils.setField(users, "authUserQuery", (AuthUserQuery) proxy.getProxy());
        ReflectionTestUtils.setField(users, "baseMapper", mapper);
        ReflectionTestUtils.setField(users, "touchIntervalSeconds", 30L);
    }

    @AfterEach
    void cleanUp() {
        BaseContextHandler.remove();
        jdbc.execute("shutdown");
        if (redis != null) {
            try {
                redis.getMapCache(caches.region(UserMapper.AUTH_CACHE, false)).delete();
                redis.getBucket(prefix + ":auth:online:a").delete();
            } finally {
                redis.shutdown();
            }
        }
    }

    private Timestamp lastOnline(String id) {
        return jdbc.queryForObject("select last_online_time from base_user where id = ?", Timestamp.class, id);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
    void warmAuthenticationDoesNotQueryOrUpdateUsers() throws Exception {
        jdbc.update("update base_user set username='alice', name='A', status=true, admin_enabled=true where id='a'");
        users.setUserLogin(users.getAuthUser("a"));
        assertEquals(1, sql.selects.get());
        assertEquals(1, sql.updates.get());
        assertNotNull(lastOnline("a"));
        var interceptor = new UserAuthRestInterceptor();
        var service = new ProxyFactory(users);
        service.setProxyTargetClass(true);
        service.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(jdbc.getDataSource()),
                new AnnotationTransactionAttributeSource()));
        ReflectionTestUtils.setField(interceptor, "userBiz", service.getProxy());
        ReflectionTestUtils.setField(interceptor, "tenantContextResolver", mock(TenantContextResolver.class));
        ReflectionTestUtils.setField(interceptor, "onlineUserTracker", mock(OnlineUserTracker.class));
        var handler = new HandlerMethod(users, "getLoginUser");
        try (var token = mockStatic(StpUtil.class)) {
            token.when(StpUtil::getTokenValue).thenReturn("test");
            token.when(StpUtil::getLoginIdAsString).thenReturn("a");
            for (int i = 0; i < 100; i++) {
                BaseContextHandler.remove();
                assertTrue(interceptor.preHandle(new MockHttpServletRequest("GET", "/api/base/admin/test"),
                        new MockHttpServletResponse(), handler));
                assertEquals("alice", BaseContextHandler.getUsername());
            }
        }
        assertEquals(1, sql.selects.get());
        assertEquals(1, sql.updates.get());

        var tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(status -> {
            mapper.update(null, Wrappers.<User>update().eq("id", "a").set("admin_enabled", false));
            assertFalse(users.getAuthUser("a").getAdminEnabled());
        });
        assertFalse(users.getAuthUser("a").getAdminEnabled());
        BaseContextHandler.setUserId("operator");
        User frozen = new User();
        frozen.setId("a");
        frozen.setStatus(false);
        try (var token = mockStatic(StpUtil.class)) {
            tx.executeWithoutResult(status -> {
                assertTrue(users.updateSimpleById(frozen));
                status.setRollbackOnly();
            });
            token.verifyNoInteractions();
            assertTrue(users.getAuthUser("a").getStatus());
            tx.executeWithoutResult(status -> assertTrue(users.updateSimpleById(frozen)));
            token.verify(() -> StpUtil.kickout("a"));
        }
        assertFalse(users.getAuthUser("a").getStatus());
        mapper.deleteByIds(java.util.List.of("a", "b"));
        assertNull(users.getAuthUser("a"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
    void revokeDuringLoadCannotLeaveStaleGrant() throws Exception {
        jdbc.update("update base_user set status=true, admin_enabled=true where id='a'");
        var loaded = new CountDownLatch(1);
        var publish = new CountDownLatch(1);
        var proxy = new AspectJProxyFactory(new AuthUserQuery(mapper) {
            @Override
            @com.faber.core.config.redis.annotation.FaCacheable(name = UserMapper.AUTH_CACHE, key = "#id",
                    tenant = false, expire = 300, coordinated = true)
            public AuthUser find(String id) {
                AuthUser result = super.find(id);
                loaded.countDown();
                try {
                    assertTrue(publish.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                }
                return result;
            }
        });
        proxy.addAspect(new FaCacheAspect(caches));
        AuthUserQuery query = proxy.getProxy();
        var pool = Executors.newFixedThreadPool(2);
        try {
            var read = pool.submit(() -> query.find("a"));
            assertTrue(loaded.await(10, TimeUnit.SECONDS));
            var write = pool.submit(() -> mapper.update(null,
                    Wrappers.<User>update().eq("id", "a").set("admin_enabled", false)));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> write.get(300, TimeUnit.MILLISECONDS));
            publish.countDown();
            assertTrue(read.get(10, TimeUnit.SECONDS).adminEnabled());
            assertEquals(1, write.get(10, TimeUnit.SECONDS));
            assertFalse(users.getAuthUser("a").getAdminEnabled());
        } finally {
            publish.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void failedInvalidationStopsWrite() throws Exception {
        var gate = mock(org.redisson.api.RReadWriteLock.class);
        var write = mock(org.redisson.api.RLock.class);
        when(unavailable.getReadWriteLock(anyString())).thenReturn(gate);
        when(gate.writeLock()).thenReturn(write);
        when(write.tryLock(3, TimeUnit.SECONDS)).thenReturn(true);
        assertThrows(RuntimeException.class, () -> mapper.deleteById("a"));
        verify(write).unlock();
        assertEquals(0, sql.updates.get());
    }

    @Test
    void readsCurrentAccessFlagsAndExcludesDeletedUsers() {
        jdbc.update("update base_user set username='alice', name='A', status=true, admin_enabled=true where id='a'");
        User user = users.getAuthUser("a");
        assertEquals("alice", user.getUsername());
        assertEquals("A", user.getName());
        assertTrue(user.getAdminEnabled());
        users.setUserLogin(user);
        jdbc.update("update base_user set admin_enabled=false where id='a'");
        User revoked = users.getAuthUser("a");
        assertFalse(revoked.getAdminEnabled());
        assertNotNull(lastOnline("a"));
        jdbc.update("update base_user set status=false where id='a'");
        assertFalse(users.getAuthUser("a").getStatus());
        jdbc.update("update base_user set deleted=true where id='a'");
        assertNull(users.getAuthUser("a"));
    }

    @Test
    void throttlesByUserAndRejectsStaleSnapshots() {
        User user = new User();
        user.setId("a");
        user.setStatus(true);
        user.setName("A");
        user.setUsername("alice");
        users.setUserLogin(user);
        assertNotNull(lastOnline("a"));

        Timestamp recent = new Timestamp(System.currentTimeMillis() - 5000);
        jdbc.update("update base_user set last_online_time = ? where id = 'a'", recent);
        users.setUserLogin(user);
        assertEquals(recent, lastOnline("a"));

        user.setId("b");
        user.setLastOnlineTime(recent);
        users.setUserLogin(user);
        assertEquals("b", BaseContextHandler.getUserId());
        assertNull(lastOnline("b"));

        Date expired = new Date(System.currentTimeMillis() - 31000);
        jdbc.update("update base_user set last_online_time = ? where id = 'b'", expired);
        user.setLastOnlineTime(expired);
        users.setUserLogin(user);
        assertTrue(lastOnline("b").after(expired));
        assertEquals(recent, lastOnline("a"));
    }
}
