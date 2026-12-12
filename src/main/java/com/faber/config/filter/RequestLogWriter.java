package com.faber.config.filter;

import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import com.faber.api.base.admin.biz.LogApiBiz;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.utils.IpUtils;
import com.faber.core.vo.utils.IpAddr;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** 普通访问日志尽力写入，独立的登录和业务审计不经过此队列。 */
@Slf4j
@Component
public class RequestLogWriter {
    private final Executor executor;
    private final LogApiBiz logApiBiz;
    private final int shutdownSeconds;
    private final AtomicLong dropped = new AtomicLong();
    private boolean closed;
    private int pending;

    public RequestLogWriter(@Qualifier("executor") Executor executor, LogApiBiz logApiBiz,
                            @Value("${fa.log.shutdown-wait-seconds:10}") int shutdownSeconds) {
        this.executor = executor;
        this.logApiBiz = logApiBiz;
        this.shutdownSeconds = shutdownSeconds;
    }

    public void submit(LogApi entry) {
        String tenantId = BaseContextHandler.getTenantId();
        // NULL 留给升级前的历史日志，~ 表示采集时无租户。
        entry.setTenantId(tenantId == null || tenantId.isBlank() ? "~" : tenantId);
        long callerId = Thread.currentThread().getId();
        synchronized (this) {
            if (closed) {
                drop("服务关闭");
                return;
            }
            pending++;
        }
        try {
            executor.execute(() -> {
                try {
                    // 共享线程池满载时使用 CallerRunsPolicy，不能让业务线程执行 IP 查询和数据库写入。
                    if (Thread.currentThread().getId() == callerId) {
                        drop("线程池已满");
                        return;
                    }
                    save(entry, tenantId);
                } finally {
                    complete();
                }
            });
        } catch (RuntimeException e) {
            complete();
            drop("任务提交失败");
            log.error("请求日志任务提交失败", e);
        }
    }

    private void save(LogApi entry, String tenantId) {
        Map<String, Object> previous = BaseContextHandler.getHoldMap();
        BaseContextHandler.remove();
        try {
            BaseContextHandler.setTenantId(tenantId);
            BaseContextHandler.setUserIp(entry.getCrtHost());
            if (entry.getCrtUser() != null) {
                BaseContextHandler.setUserId(entry.getCrtUser());
                BaseContextHandler.setName(entry.getCrtName());
                BaseContextHandler.setLogin(true);
            }
            try {
                enrich(entry);
            } catch (RuntimeException e) {
                log.warn("请求日志客户端信息解析失败，保留基础记录", e);
            }
            if (!logApiBiz.save(entry)) log.error("请求日志未写入，路由 {}", entry.getUrl());
        } catch (RuntimeException e) {
            log.error("请求日志写入失败，路由 {}", entry.getUrl(), e);
        } finally {
            if (previous == null) BaseContextHandler.remove();
            else BaseContextHandler.setHoldMap(previous);
        }
    }

    private static void enrich(LogApi entry) {
        UserAgent ua = UserAgentUtil.parse(entry.getAgent());
        if (ua != null) {
            entry.setOs(ua.getOs().toString());
            entry.setBrowser(ua.getBrowser().toString());
            entry.setVersion(ua.getVersion());
            entry.setMobile(ua.isMobile());
        }
        if (entry.getCrtHost() == null) return;
        IpAddr ip = IpUtils.getIpAddrByApi(entry.getCrtHost());
        if (ip != null) {
            entry.setPro(ip.getPro());
            entry.setCity(ip.getCity());
            entry.setAddr(ip.getAddr());
        }
    }

    private void drop(String reason) {
        long count = dropped.incrementAndGet();
        if (count == 1 || count % 100 == 0) {
            log.warn("请求日志丢弃，原因 {}，累计 {} 条", reason, count);
        }
    }

    private synchronized void complete() {
        if (--pending == 0 && closed) notifyAll();
    }

    @PreDestroy
    synchronized void shutdown() {
        closed = true;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(shutdownSeconds);
        while (pending > 0) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) break;
            try {
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (pending > 0) log.warn("停止等待，仍有 {} 条请求日志未完成", pending);
    }
}
