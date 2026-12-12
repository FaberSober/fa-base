package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.faber.api.base.admin.entity.ConfigSys;
import com.faber.api.base.admin.entity.Department;
import com.faber.api.base.admin.entity.Dict;
import com.faber.api.base.admin.entity.DictData;
import com.faber.api.base.admin.entity.User;
import com.faber.api.base.admin.mapper.ConfigSysMapper;
import com.faber.api.base.admin.mapper.DepartmentMapper;
import com.faber.api.base.admin.mapper.DictDataMapper;
import com.faber.api.base.admin.mapper.DictMapper;
import com.faber.api.base.rbac.biz.RbacMenuBiz;
import com.faber.api.base.rbac.entity.RbacMenu;
import com.faber.api.base.rbac.entity.RbacRoleMenu;
import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.api.base.rbac.mapper.RbacMenuMapper;
import com.faber.api.base.rbac.mapper.RbacRoleMenuMapper;
import com.faber.core.config.mybatis.interceptor.FaTenantInterceptor;
import com.faber.core.config.redis.FaRedisCache;
import com.faber.core.config.redis.aspect.FaCacheAspect;
import com.faber.core.config.redis.interceptor.CacheInvalidationInterceptor;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FA_TEST_REDIS_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BusinessCacheTest {
    private RedissonClient redis;
    private FaRedisCache caches;
    private SqlSessionTemplate sessions;
    private JdbcTemplate jdbc;

    @BeforeAll
    void setup() throws Exception {
        Config config = new Config();
        config.useSingleServer().setAddress(System.getenv("FA_TEST_REDIS_URL"))
                .setPassword(System.getenv("FA_TEST_REDIS_PASSWORD")).setConnectionMinimumIdleSize(1);
        redis = Redisson.create(config);
        caches = new FaRedisCache(redis, "fa-test:" + UUID.randomUUID());
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;NON_KEYWORDS=VALUE,LEVEL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new FaTenantInterceptor());
        factory.setPlugins(plugins, new CacheInvalidationInterceptor(caches));
        sessions = new SqlSessionTemplate(factory.getObject());
        for (Class<?> mapper : List.of(ConfigSysMapper.class, DictMapper.class, DictDataMapper.class,
                DepartmentMapper.class, RbacMenuMapper.class, RbacRoleMenuMapper.class)) {
            sessions.getConfiguration().addMapper(mapper);
        }
        for (Class<?> entity : List.of(ConfigSys.class, Dict.class, DictData.class,
                Department.class, RbacMenu.class, RbacRoleMenu.class)) {
            var info = TableInfoHelper.getTableInfo(entity);
            String fields = info.getFieldList().stream().map(field -> field.getColumn() +
                    (field.getPropertyType() == Boolean.class ? " boolean default false" : " varchar"))
                    .collect(Collectors.joining(", "));
            jdbc.execute("create table " + info.getTableName() + " (id varchar, " + fields + ")");
        }
    }

    @AfterEach
    void reset() {
        BaseContextHandler.remove();
    }

    @AfterAll
    void close() {
        if (jdbc != null) jdbc.execute("shutdown");
        if (redis == null) return;
        try {
            for (String name : List.of("system:public", "dict", "menu:navigation")) {
                redis.getMapCache(caches.region(name, false)).delete();
            }
        } finally {
            redis.shutdown();
        }
    }

    private <T> T proxy(T target, Class<?> mapper) {
        ReflectionTestUtils.setField(target, "baseMapper", sessions.getMapper(mapper));
        var proxy = new AspectJProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAspect(new FaCacheAspect(caches));
        return proxy.getProxy();
    }

    private int size(String name) {
        return redis.getMapCache(caches.region(name, false)).size();
    }

    @Test
    void publicSettings() {
        var target = new ConfigSysBiz();
        var setting = new FaSetting();
        setting.setUrl(new FaSetting.Url());
        setting.setConfig(new FaSetting.Config());
        ReflectionTestUtils.setField(target, "faSetting", setting);
        var biz = proxy(target, ConfigSysMapper.class);
        jdbc.update("insert into base_config_sys(id,data) values ('1',?)", "{\"title\":\"before\"}");
        assertEquals("before", biz.getSystemConfig().getTitle());
        assertEquals(1, size("system:public"));
        assertEquals("before", biz.getSystemConfig().getTitle());
        sessions.getMapper(ConfigSysMapper.class).update(null,
                Wrappers.<ConfigSys>update().eq("id", "1").set("data", "{\"title\":\"after\"}"));
        assertEquals("after", biz.getSystemConfig().getTitle());
    }

    @Test
    void linkedOptionsAndCode() {
        var target = new DictBiz();
        target.dictDataBiz = proxy(new DictDataBiz(), DictDataMapper.class);
        var biz = proxy(target, DictMapper.class);
        jdbc.update("insert into base_dict(id,code,type,name) values ('1','test','1','first')");
        jdbc.update("insert into base_dict_data(id,dict_id,label) values ('2','1','old')");
        assertEquals("first", biz.getByCode("test").getName());
        assertEquals("old", biz.getOptionsByCode("test").get(0).getLabel());
        assertEquals(2, size("dict"));
        assertEquals("first", biz.getByCode("test").getName());
        assertEquals("old", biz.getOptionsByCode("test").get(0).getLabel());
        DictData data = new DictData();
        data.setId(2);
        data.setLabel("changed");
        sessions.getMapper(DictDataMapper.class).updateById(data);
        assertEquals(0, size("dict"));
        assertEquals("changed", biz.getOptionsByCode("test").get(0).getLabel());
        sessions.getMapper(DictMapper.class).deleteById(1);
        assertTrue(biz.getOptionsByCode("test").isEmpty());
    }

    @Test
    void departmentNamesAreCachedOnlyWithinTheRequest() {
        var users = new UserBiz();
        ReflectionTestUtils.setField(users, "departmentBiz", proxy(new DepartmentBiz(), DepartmentMapper.class));
        jdbc.update("insert into base_department(id,tenant_id,name) values ('d','a','A'),('d','b','B')");
        TenantContext.setTenantId("a");
        assertEquals("A", departmentName(users));
        BaseContextHandler.remove();
        TenantContext.setTenantId("b");
        assertEquals("B", departmentName(users));
        Department update = new Department();
        update.setId("d");
        update.setName("B2");
        sessions.getMapper(DepartmentMapper.class).updateById(update);
        assertEquals("B", departmentName(users));
        BaseContextHandler.remove();
        TenantContext.setTenantId("b");
        assertEquals("B2", departmentName(users));
    }

    private String departmentName(UserBiz users) {
        User user = new User();
        user.setDepartmentId("d");
        users.decorateOne(user);
        return user.getDepartmentName();
    }

    @Test
    void navigationTracksMenuAndRoleMenuWrites() {
        var biz = proxy(new RbacMenuBiz(), RbacMenuMapper.class);
        jdbc.update("insert into base_rbac_menu(id,scope,status,name) values ('1','1',true,'web')");
        jdbc.update("insert into base_rbac_role_menu(id,role_id,menu_id) values ('2','3','1')");
        assertEquals("web", biz.listNavigationMenus(RbacMenuScopeEnum.WEB).get(0).getName());
        assertTrue(biz.listNavigationMenus(RbacMenuScopeEnum.APP).isEmpty());
        assertEquals(2, size("menu:navigation"));
        assertEquals("web", biz.listNavigationMenus(RbacMenuScopeEnum.WEB).get(0).getName());
        sessions.getMapper(RbacRoleMenuMapper.class).deleteById(2L);
        assertEquals(0, size("menu:navigation"));
        assertEquals(1, biz.listNavigationMenus(RbacMenuScopeEnum.WEB).size());
        sessions.getMapper(RbacMenuMapper.class).deleteById(1L);
        assertTrue(biz.listNavigationMenus(RbacMenuScopeEnum.WEB).isEmpty());
    }
}
