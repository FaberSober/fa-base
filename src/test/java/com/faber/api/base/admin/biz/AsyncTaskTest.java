package com.faber.api.base.admin.biz;

import com.alibaba.druid.DbType;
import com.alibaba.druid.sql.SQLUtils;
import com.faber.api.base.admin.entity.AsyncTask;
import com.faber.api.base.admin.mapper.AsyncTaskMapper;
import com.faber.api.base.admin.vo.dto.FaSqlHeader;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.exception.BuzzException;
import com.faber.core.service.SocketTaskProgressService;
import com.faber.core.vo.socket.SocketTaskVo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AsyncTaskTest {

    @AfterEach
    void clearContext() {
        BaseContextHandler.remove();
    }

    @Test
    void migrationHeadersAreParsedAndVersionsUnique() throws Exception {
        SystemUpdateLogBiz parser = new SystemUpdateLogBiz();
        for (String dialect : List.of("mysql", "postgre")) {
            ClassPathResource resource = new ClassPathResource("sql/fa-base/" + dialect + "/1.0.57_base_async_task.sql");
            FaSqlHeader header = parser.getSqlFileHeader(resource);
            assertEquals(1_000_057L, header.getVer());
            assertNotNull(header.getInfo());
            assertFalse(header.getInfo().isBlank());

            try (var input = resource.getInputStream()) {
                String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                var statements = SQLUtils.parseStatements(sql,
                        "mysql".equals(dialect) ? DbType.mysql : DbType.postgresql);
                assertFalse(statements.isEmpty());
            }

            List<FaSqlHeader> headers = parser.loadAndValidateSqlHeaders("fa-base", dialect);
            assertEquals(headers.size(), headers.stream().map(FaSqlHeader::getVer).distinct().count());
        }
    }

    @Test
    void lifecyclePersistsAndPushesSocketProgress() {
        AsyncTaskMapper mapper = mock(AsyncTaskMapper.class);
        SocketTaskProgressService socketService = mock(SocketTaskProgressService.class);
        AsyncTaskBiz biz = new AsyncTaskBiz();
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);
        ReflectionTestUtils.setField(biz, "socketTaskProgressService", socketService);

        when(mapper.insert(any(AsyncTask.class))).thenReturn(1);
        AsyncTask created = biz.createTask("voca:wordbook_import", "10", "word-atlas.json", "f1", "{\"mode\":\"fill\"}");
        assertNotNull(created.getId());
        assertEquals(32, created.getId().length());
        assertEquals(AsyncTask.STATUS_PENDING, created.getStatus());

        when(mapper.selectById(created.getId())).thenReturn(created);
        when(mapper.updateById(any(AsyncTask.class))).thenReturn(1);

        biz.startTask(created.getId(), 100);
        assertEquals(AsyncTask.STATUS_RUNNING, created.getStatus());
        assertEquals(100, created.getTotal());
        assertNotNull(created.getBeginTime());

        biz.updateProgress(created.getId(), 50, 48, 2, "已处理 50/100");
        assertEquals(50, created.getProcessed());
        assertEquals(48, created.getSuccessCount());
        assertEquals(2, created.getFailCount());

        biz.completeTask(created.getId(), 100, 98, 2, "{\"created\":98}", "导入完成");
        assertEquals(AsyncTask.STATUS_SUCCESS, created.getStatus());
        assertEquals("{\"created\":98}", created.getResultJson());
        assertNotNull(created.getEndTime());

        ArgumentCaptor<SocketTaskVo> captor = ArgumentCaptor.forClass(SocketTaskVo.class);
        verify(socketService, times(3)).sendTaskProgress(captor.capture());
        List<SocketTaskVo> pushed = captor.getAllValues();
        assertEquals("RUNNING", pushed.get(0).getStatus());
        assertEquals(100, pushed.get(0).getTotal());
        assertEquals("RUNNING", pushed.get(1).getStatus());
        assertEquals(50, pushed.get(1).getCur());
        assertEquals("COMPLETED", pushed.get(2).getStatus());
        assertEquals(100, pushed.get(2).getCur());
        assertEquals(2, pushed.get(2).getError());
    }

    @Test
    void failTaskTruncatesLongErrorMessage() {
        AsyncTaskMapper mapper = mock(AsyncTaskMapper.class);
        SocketTaskProgressService socketService = mock(SocketTaskProgressService.class);
        AsyncTaskBiz biz = new AsyncTaskBiz();
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);
        ReflectionTestUtils.setField(biz, "socketTaskProgressService", socketService);

        AsyncTask task = new AsyncTask();
        task.setId("task-err-1");
        task.setTaskName("test-import");
        task.setTotal(10);
        when(mapper.selectById("task-err-1")).thenReturn(task);
        when(mapper.updateById(any(AsyncTask.class))).thenReturn(1);

        String longError = "E".repeat(1500);
        biz.failTask("task-err-1", 3, 2, 1, longError);
        assertEquals(AsyncTask.STATUS_FAILED, task.getStatus());
        assertEquals(1000, task.getErrorMsg().length());
        assertNotNull(task.getEndTime());

        ArgumentCaptor<SocketTaskVo> captor = ArgumentCaptor.forClass(SocketTaskVo.class);
        verify(socketService).sendTaskProgress(captor.capture());
        assertEquals("FAILED", captor.getValue().getStatus());
        assertEquals(1000, captor.getValue().getMessage().length());
    }

    @Test
    void getOwnedTaskRejectsOtherUsers() {
        AsyncTaskMapper mapper = mock(AsyncTaskMapper.class);
        AsyncTaskBiz biz = new AsyncTaskBiz();
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);

        AsyncTask task = new AsyncTask();
        task.setId("task-1");
        task.setCrtUser("user-a");
        when(mapper.selectById("task-1")).thenReturn(task);

        BaseContextHandler.setUserId("user-b");
        assertThrows(BuzzException.class, () -> biz.getOwnedTask("task-1"));

        BaseContextHandler.setUserId("user-a");
        assertSame(task, biz.getOwnedTask("task-1"));
    }
}
