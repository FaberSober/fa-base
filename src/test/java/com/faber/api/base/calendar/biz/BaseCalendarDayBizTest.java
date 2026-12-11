package com.faber.api.base.calendar.biz;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.faber.api.base.calendar.entity.BaseCalendar;
import com.faber.api.base.calendar.entity.BaseCalendarDay;
import com.faber.api.base.calendar.enums.BaseCalendarDayTypeEnum;
import com.faber.api.base.calendar.mapper.BaseCalendarDayMapper;
import com.faber.api.base.calendar.mapper.BaseCalendarMapper;
import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BaseCalendarDayBizTest {

    @Test
    void rejectsInconsistentHolidayState() {
        BaseCalendarMapper mapper = enabledCalendarMapper();
        BaseCalendarDayBiz biz = new BaseCalendarDayBiz(mapper);
        BaseCalendarDay day = day(BaseCalendarDayTypeEnum.HOLIDAY, true);

        assertThrows(BuzzException.class, () -> biz.saveBefore(day));
    }

    @Test
    void acceptsMakeupWorkdayOnWeekend() {
        BaseCalendarMapper mapper = enabledCalendarMapper();
        BaseCalendarDayBiz biz = new BaseCalendarDayBiz(mapper);
        BaseCalendarDay day = day(BaseCalendarDayTypeEnum.MAKEUP_WORKDAY, true);

        assertDoesNotThrow(() -> biz.saveBefore(day));
    }

    @Test
    void readsDisabledCalendarHistoryButRejectsWrites() {
        BaseCalendarMapper mapper = mock(BaseCalendarMapper.class);
        when(mapper.selectCount(any())).thenReturn(1L);
        BaseCalendarDayMapper dayMapper = mock(BaseCalendarDayMapper.class);
        BaseCalendarDayBiz biz = new BaseCalendarDayBiz(mapper) {
            @Override
            public LambdaQueryChainWrapper<BaseCalendarDay> lambdaQuery() {
                return new LambdaQueryChainWrapper<>(dayMapper, BaseCalendarDay.class);
            }
        };
        BaseCalendarDay record = day(BaseCalendarDayTypeEnum.HOLIDAY, false);
        record.setCalendarCode("US_STOCK");
        when(dayMapper.selectList(any())).thenReturn(List.of(record));

        assertEquals(List.of(record), biz.listByYear("us_stock", 2026));
        assertThrows(BuzzException.class, () -> biz.saveBefore(record));
        when(mapper.selectCount(any())).thenReturn(0L);
        assertThrows(BuzzException.class, () -> biz.listByYear("unknown", 2026));
    }

    private BaseCalendarMapper enabledCalendarMapper() {
        BaseCalendarMapper mapper = mock(BaseCalendarMapper.class);
        BaseCalendar calendar = new BaseCalendar();
        calendar.setCalendarCode("CN_OA");
        calendar.setEnabled(true);
        when(mapper.selectEnabledByCode(eq("CN_OA"), eq(true), eq(false))).thenReturn(calendar);
        return mapper;
    }

    private BaseCalendarDay day(BaseCalendarDayTypeEnum type, boolean open) {
        BaseCalendarDay day = new BaseCalendarDay();
        day.setCalendarCode("cn_oa");
        day.setCalendarDate(LocalDate.of(2026, 9, 13));
        day.setDayType(type);
        day.setIsOpen(open);
        return day;
    }
}
