package com.faber.api.base.telemetry.service;

import com.faber.api.base.telemetry.biz.StatApiDailyBiz;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import lombok.RequiredArgsConstructor;
import com.faber.core.context.TenantContext;
import org.redisson.api.RLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class ApiActivityAggregateService {
    private final StatApiDailyBiz daily;
    private final FaRedisUtils redis;

    @Scheduled(cron = "30 */5 * * * ?")
    public void today() {
        LocalDate now = LocalDate.now();
        rebuild(now, now, null);
    }

    @Scheduled(cron = "0 15 0 * * ?")
    public void yesterday() {
        LocalDate day = LocalDate.now().minusDays(1);
        rebuild(day, day, null);
    }

    public int rebuildForCaller(LocalDate start, LocalDate end, boolean tenantEnabled) {
        String tenant = tenantEnabled && !TenantContext.isSuperAdminWithoutTenant() ? TenantContext.requireTenantId() : null;
        return rebuild(start, end, tenant);
    }

    private int rebuild(LocalDate start, LocalDate end, String scope) {
        RLock lock = redis.getLock("api-activity:aggregate");
        if (!lock.tryLock()) {
            throw new BuzzException("API 统计任务正在执行，请稍后重试");
        }
        try {
            int count = 0;
            for (LocalDate day = end; !day.isBefore(start); day = day.minusDays(1)) {
                if (daily.replaceDay(day, scope)) count++;
            }
            return count;
        } finally {
            lock.unlock();
        }
    }
}
