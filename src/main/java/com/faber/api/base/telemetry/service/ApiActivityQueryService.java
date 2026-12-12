package com.faber.api.base.telemetry.service;

import com.faber.api.base.telemetry.biz.StatApiDailyBiz;
import com.faber.api.base.telemetry.vo.ApiActivityDay;
import com.faber.api.base.telemetry.vo.ApiActivityRank;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class ApiActivityQueryService {
    private final StatApiDailyBiz daily;
    private final FaSetting settings;

    public record Day(String date, long total, long errors, long duration, long users) {}
    public record Report(List<Day> days, List<ApiActivityRank> ranking, long users) {}

    public Report report(LocalDate start, LocalDate end, String userId, boolean ranking) {
        String tenantId = settings.isTenantEnabled() && !TenantContext.isSuperAdminWithoutTenant()
                ? TenantContext.requireTenantId() : null;
        if (userId != null && userId.isBlank()) userId = null;

        Map<LocalDate, Day> days = new TreeMap<>();
        // 仅在有统计依据的日期给无调用的用户补零。
        if (userId != null) {
            for (LocalDate date : daily.coveredDates(start, end, tenantId)) {
                days.put(date, new Day(date.toString(), 0, 0, 0, 0));
            }
        }
        for (ApiActivityDay row : daily.days(start, end, tenantId, userId)) {
            days.put(row.date(), new Day(row.date().toString(), row.total(), row.errors(), row.duration(), row.users()));
        }
        List<ApiActivityRank> ranks = ranking ? daily.ranking(start, end, tenantId, userId) : List.of();
        return new Report(List.copyOf(days.values()), ranks, ranks.size());
    }
}
