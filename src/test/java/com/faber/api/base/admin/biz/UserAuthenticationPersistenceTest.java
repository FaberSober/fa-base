package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.faber.api.base.admin.entity.User;
import com.faber.api.base.admin.mapper.UserMapper;
import com.faber.core.context.BaseContextHandler;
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

class UserAuthenticationPersistenceTest {

    private final UserBiz users = new UserBiz();
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                create table base_user (id varchar primary key, deleted boolean default false,
                    username varchar, name varchar, status boolean, admin_enabled boolean, last_online_time timestamp)
                """);
        jdbc.update("insert into base_user(id) values ('a'), ('b')");
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setGlobalConfig(new GlobalConfig().setDbConfig(new GlobalConfig.DbConfig()
                .setLogicNotDeleteValue("false").setLogicDeleteValue("true")));
        var sessions = new SqlSessionTemplate(factory.getObject());
        sessions.getConfiguration().addMapper(UserMapper.class);
        ReflectionTestUtils.setField(users, "baseMapper", sessions.getMapper(UserMapper.class));
        ReflectionTestUtils.setField(users, "touchIntervalSeconds", 30L);
    }

    @AfterEach
    void cleanUp() {
        BaseContextHandler.remove();
        jdbc.execute("shutdown");
    }

    private Timestamp lastOnline(String id) {
        return jdbc.queryForObject("select last_online_time from base_user where id = ?", Timestamp.class, id);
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
        assertNotNull(revoked.getLastOnlineTime());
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
