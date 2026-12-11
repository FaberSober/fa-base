package com.faber.api.base.calendar.biz;

import com.faber.api.base.calendar.entity.BaseCalendar;
import com.faber.api.base.calendar.mapper.BaseCalendarDayMapper;
import com.faber.api.base.calendar.mapper.BaseCalendarMapper;
import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.Serializable;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BaseCalendarBizTest {

    private static final Serializable CALENDAR_ID = 7L;
    private final BaseCalendarMapper calendarMapper = mock(BaseCalendarMapper.class);
    private final BaseCalendarDayMapper dayMapper = mock(BaseCalendarDayMapper.class);
    private final BaseCalendarBiz biz = new BaseCalendarBiz(dayMapper);

    BaseCalendarBizTest() {
        ReflectionTestUtils.setField(biz, "baseMapper", calendarMapper);
    }

    @Test
    void deletesDaysBeforeDeletingDefinition() {
        givenCalendar();
        when(calendarMapper.deleteByIdIgnoreLogic(CALENDAR_ID)).thenReturn(1);

        assertTrue(biz.removeById(CALENDAR_ID));

        var calls = inOrder(calendarMapper, dayMapper);
        calls.verify(calendarMapper).selectOne(any());
        calls.verify(dayMapper).deleteByCalendarCodeIgnoreLogic("CN_OA");
        calls.verify(calendarMapper).deleteByIdIgnoreLogic(CALENDAR_ID);
    }

    @Test
    void ignoresRepeatedDeletion() {
        assertFalse(biz.removeById(CALENDAR_ID));
        verifyNoInteractions(dayMapper);
    }

    @Test
    void throwsWhenDefinitionDeletionFailsSoTransactionCanRollBack() {
        givenCalendar();
        assertThrows(BuzzException.class, () -> biz.removeById(CALENDAR_ID));
    }

    private void givenCalendar() {
        BaseCalendar calendar = new BaseCalendar();
        calendar.setCalendarCode("CN_OA");
        when(calendarMapper.selectOne(any())).thenReturn(calendar);
    }
}
