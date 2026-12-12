package com.faber.config.filter;

import com.faber.api.base.admin.biz.LogApiBiz;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.core.config.thread.TrackingThreadPoolTaskExecutor;
import com.faber.core.context.BaseContextHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RequestLogWriterTest {
    private final TrackingThreadPoolTaskExecutor pool = new TrackingThreadPoolTaskExecutor();
    private final LogApiBiz biz = mock(LogApiBiz.class);
    private final RequestLogWriter writer = new RequestLogWriter(pool, biz, 3);

    @BeforeEach
    void start() {
        pool.setCorePoolSize(1);
        pool.setMaxPoolSize(1);
        pool.setQueueCapacity(1);
        pool.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        pool.initialize();
    }

    @AfterEach
    void stop() {
        BaseContextHandler.remove();
        writer.shutdown();
        pool.destroy();
    }

    @Test
    void newLogWithoutTenantIsDistinctFromLegacyLogs() {
        BaseContextHandler.remove();
        LogApi entry = new LogApi();
        writer.submit(entry);
        assertEquals("~", entry.getTenantId());
    }

    @Test
    void queuedTaskUsesOriginalTenantAndRestoresWorkerAfterFailure() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        pool.execute(() -> {
            BaseContextHandler.setTenantId("worker");
            BaseContextHandler.setToken("worker-token");
            try {
                release.await(5, SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        LogApi entry = new LogApi();
        entry.setCrtUser("user");
        entry.setCrtName("姓名");
        entry.setAgent("Mozilla/5.0 Chrome/120.0.0.0 Safari/537.36");
        AtomicReference<String> observed = new AtomicReference<>();
        when(biz.save(entry)).thenAnswer(call -> {
            observed.set(BaseContextHandler.getTenantId() + "/" + BaseContextHandler.getUserId()
                    + "/" + BaseContextHandler.getName() + "/" + BaseContextHandler.getToken());
            throw new IllegalStateException("模拟日志写入失败");
        });
        BaseContextHandler.setTenantId("original");
        BaseContextHandler.setToken("request-token");
        writer.submit(entry);
        BaseContextHandler.setTenantId("changed");
        release.countDown();
        writer.shutdown();
        assertEquals("original/user/姓名/null", observed.get());
        assertEquals("original", entry.getTenantId());
        assertNotNull(entry.getBrowser());
        assertEquals("changed", BaseContextHandler.getTenantId());
        assertEquals("worker/worker-token", pool.getThreadPoolExecutor().submit(() ->
                BaseContextHandler.getTenantId() + "/" + BaseContextHandler.getToken()).get(2, SECONDS));
    }

    @Test
    void slowSaveAndSaturationNeverWriteOnCallerAndShutdownDrainsQueue() throws Exception {
        LogApi first = new LogApi();
        LogApi queued = new LogApi();
        LogApi overflow = new LogApi();
        first.setUrl("/first");
        queued.setUrl("/queued");
        overflow.setUrl("/overflow");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Thread> worker = new AtomicReference<>();
        when(biz.save(first)).thenAnswer(call -> {
            worker.set(Thread.currentThread());
            started.countDown();
            return release.await(5, SECONDS);
        });
        when(biz.save(queued)).thenReturn(true);
        try {
            writer.submit(first);
            assertTrue(started.await(2, SECONDS));
            assertNotSame(Thread.currentThread(), worker.get());
            writer.submit(queued);
            writer.submit(overflow);
            verify(biz, never()).save(overflow);
            verify(biz, never()).save(queued);
        } finally {
            release.countDown();
        }
        writer.shutdown();
        verify(biz).save(queued);
        writer.submit(overflow);
        verify(biz, never()).save(overflow);
    }

    @Test
    void rejectionAndDrainTimeoutDoNotBreakRequests() {
        var rejected = new RequestLogWriter(task -> { throw new RejectedExecutionException(); }, biz, 0);
        assertDoesNotThrow(() -> rejected.submit(new LogApi()));
        rejected.shutdown();
        var queue = new ArrayBlockingQueue<Runnable>(1);
        var paused = new RequestLogWriter(queue::add, biz, 0);
        paused.submit(new LogApi());
        assertTimeout(java.time.Duration.ofSeconds(1), paused::shutdown);
        verifyNoInteractions(biz);
    }
}
