package com.faber.api.base.telemetry.biz;

import com.faber.api.base.telemetry.entity.StatApiDaily;
import com.faber.api.base.telemetry.vo.ApiActivityDay;
import com.faber.api.base.telemetry.vo.ApiActivityRank;
import com.faber.api.base.telemetry.mapper.StatApiDailyMapper;
import com.faber.core.web.biz.BaseBiz;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StatApiDailyBiz extends BaseBiz<StatApiDailyMapper, StatApiDaily> {
    private final TransactionTemplate transactions;

    public List<LocalDate> coveredDates(LocalDate start, LocalDate end, String tenantId) {
        return baseMapper.selectCoveredDates(start, end, tenantId);
    }

    public List<ApiActivityDay> days(LocalDate start, LocalDate end, String tenantId, String userId) {
        return baseMapper.selectDays(start, end, tenantId, userId);
    }

    public List<ApiActivityRank> ranking(LocalDate start, LocalDate end, String tenantId, String userId) {
        return baseMapper.selectRanking(start, end, tenantId, userId);
    }

    public boolean replaceDay(LocalDate day, String tenantId) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            baseMapper.deleteDay(day, tenantId);
            int count = baseMapper.insertAggregates(day, day.atStartOfDay(), day.plusDays(1).atStartOfDay(),
                    YearMonth.from(day).toString(), tenantId);
            // 日志已归档或清理时回滚删除，保留已有统计。
            if (count == 0) status.setRollbackOnly();
            return count > 0;
        }));
    }
}
