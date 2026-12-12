package com.faber.api.base.telemetry.mapper;

import com.faber.api.base.telemetry.entity.StatApiDaily;
import com.faber.api.base.telemetry.vo.ApiActivityDay;
import com.faber.api.base.telemetry.vo.ApiActivityRank;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface StatApiDailyMapper extends FaBaseMapper<StatApiDaily> {
    List<LocalDate> selectCoveredDates(@Param("start") LocalDate start, @Param("end") LocalDate end,
                                       @Param("tenantId") String tenantId);

    List<ApiActivityDay> selectDays(@Param("start") LocalDate start, @Param("end") LocalDate end,
                                    @Param("tenantId") String tenantId, @Param("userId") String userId);

    List<ApiActivityRank> selectRanking(@Param("start") LocalDate start, @Param("end") LocalDate end,
                                        @Param("tenantId") String tenantId, @Param("userId") String userId);

    int deleteDay(@Param("day") LocalDate day, @Param("tenantId") String tenantId);

    int insertAggregates(@Param("day") LocalDate day, @Param("start") LocalDateTime start,
                         @Param("end") LocalDateTime end, @Param("month") String month,
                         @Param("tenantId") String tenantId);
}
