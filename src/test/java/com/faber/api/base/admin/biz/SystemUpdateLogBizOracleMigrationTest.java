package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.faber.api.base.FaBaseDbInit;
import com.faber.api.base.admin.entity.SystemUpdateLog;
import com.faber.api.base.admin.mapper.SystemUpdateLogMapper;
import com.faber.api.base.admin.vo.dto.FaSqlHeader;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Types;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class SystemUpdateLogBizOracleMigrationTest {

    @Test
    void shouldCallOracleLockThroughPlsqlAndRejectFailure() throws Exception {
        var biz = new SystemUpdateLogBiz();
        var connection = mock(Connection.class);
        var request = mock(CallableStatement.class);
        var release = mock(CallableStatement.class);
        when(connection.prepareCall("{? = call DBMS_LOCK.REQUEST(?, 6, ?)}")).thenReturn(request);
        when(connection.prepareCall("{? = call DBMS_LOCK.RELEASE(?)}")).thenReturn(release);
        ReflectionTestUtils.invokeMethod(biz, "acquireDbInitLock", connection, "test", "oracle");
        verify(request).registerOutParameter(1, Types.INTEGER);
        verify(request).setInt(3, 120);
        verify(request).execute();
        ReflectionTestUtils.invokeMethod(biz, "releaseDbInitLock", connection, "test", "oracle");
        verify(release).registerOutParameter(1, Types.INTEGER);
        verify(release).execute();
        when(request.getInt(1)).thenReturn(1);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> ReflectionTestUtils.invokeMethod(biz, "acquireDbInitLock", connection, "test", "oracle"));
    }

    @Test
    void shouldRecoverMissingEarlierOracleVersionsAfterVersion47() throws Exception {
        assertExecutedVersions("oracle", List.of(1_000_041L), List.of(42, 46, 48));
    }

    @Test
    void shouldSkipSuccessfullyRecoveredOracleVersions() throws Exception {
        assertExecutedVersions("oracle", List.of(1_000_041L, 1_000_042L, 1_000_046L), List.of(48));
    }

    @Test
    void shouldKeepLatestVersionBehaviorForMysql() throws Exception {
        assertExecutedVersions("mysql", List.of(), List.of(48));
    }

    private void assertExecutedVersions(String databaseType, List<Long> completedVersions,
                                        List<Integer> expectedVersions) throws Exception {
        SystemUpdateLogBiz biz = spy(new SystemUpdateLogBiz());
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement tableProbe = mock(PreparedStatement.class);
        Statement statement = mock(Statement.class);
        SystemUpdateLogMapper mapper = mock(SystemUpdateLogMapper.class);
        ReflectionTestUtils.setField(biz, "dataSource", dataSource);
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(tableProbe);
        when(tableProbe.executeQuery()).thenReturn(mock(ResultSet.class));
        when(connection.createStatement()).thenReturn(statement);
        List<FaSqlHeader> headers = List.of(40, 41, 42, 46, 47, 48).stream().map(this::header).toList();
        doReturn(headers).when(biz).loadAndValidateSqlHeaders("fa-base", databaseType);

        SystemUpdateLog latestLog = log(1_000_047L);
        Page<SystemUpdateLog> latestPage = new Page<>();
        latestPage.setRecords(List.of(latestLog));
        when(mapper.selectPage(any(Page.class), any())).thenReturn(latestPage, new Page<>());
        when(mapper.selectList(any(QueryWrapper.class))).thenAnswer(invocation -> {
            QueryWrapper<SystemUpdateLog> wrapper = invocation.getArgument(0);
            if (wrapper.getSqlSegment().contains("BETWEEN")) {
                // 补执行判断必须只读取成功日志，失败版本仍需要执行。
                assertEquals(true, wrapper.getParamNameValuePairs().containsValue(SystemUpdateLogBiz.STATUS_SUCCESS));
                return completedVersions.stream().map(this::log).toList();
            }
            return List.of();
        });
        when(mapper.insert(any(SystemUpdateLog.class))).thenReturn(1);

        ReflectionTestUtils.invokeMethod(biz, "initOneBuzz", new FaBaseDbInit(), databaseType, true, true);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement, times(expectedVersions.size())).execute(sql.capture());
        assertEquals(expectedVersions.stream().map(version -> "SELECT " + version + " FROM DUAL").toList(),
                sql.getAllValues());
        verify(mapper, times(expectedVersions.size())).insert(any(SystemUpdateLog.class));
    }

    private SystemUpdateLog log(long version) {
        SystemUpdateLog log = new SystemUpdateLog();
        log.setVer(version);
        return log;
    }

    private FaSqlHeader header(int version) {
        FaSqlHeader header = new FaSqlHeader();
        header.setVer(1_000_000L + version);
        header.setVerNo("V1.0." + version);
        header.setSql("SELECT " + version + " FROM DUAL;");
        return header;
    }
}
