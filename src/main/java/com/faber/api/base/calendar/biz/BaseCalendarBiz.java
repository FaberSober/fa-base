package com.faber.api.base.calendar.biz;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.faber.api.base.calendar.entity.BaseCalendar;
import com.faber.api.base.calendar.mapper.BaseCalendarDayMapper;
import com.faber.api.base.calendar.mapper.BaseCalendarMapper;
import com.faber.core.exception.BuzzException;
import com.faber.core.web.biz.BaseBiz;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.Serializable;
import java.util.Locale;

/** 统一日历定义管理。日历编码一旦被使用，不允许通过后台修改。 */
@Service
public class BaseCalendarBiz extends BaseBiz<BaseCalendarMapper, BaseCalendar> {

    private final BaseCalendarDayMapper calendarDayMapper;

    public BaseCalendarBiz(BaseCalendarDayMapper calendarDayMapper) {
        this.calendarDayMapper = calendarDayMapper;
    }

    @Override
    public boolean save(BaseCalendar entity) {
        normalize(entity);
        if (lambdaQuery().eq(BaseCalendar::getCalendarCode, entity.getCalendarCode()).count() > 0) {
            throw new BuzzException("日历编码重复: " + entity.getCalendarCode());
        }
        return super.save(entity);
    }

    @Override
    public boolean updateById(BaseCalendar entity) {
        if (entity == null || entity.getId() == null) {
            throw new BuzzException("日历ID不能为空");
        }
        BaseCalendar current = getById(entity.getId());
        if (current == null) {
            throw new BuzzException("日历不存在");
        }
        entity.setCalendarCode(current.getCalendarCode());
        normalize(entity);
        return super.updateById(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Serializable id) {
        BaseCalendar calendar = baseMapper.selectOne(Wrappers.<BaseCalendar>lambdaQuery()
                .eq(BaseCalendar::getId, id)
                .last("FOR UPDATE"));
        if (calendar == null) {
            return false;
        }
        calendarDayMapper.deleteByCalendarCodeIgnoreLogic(calendar.getCalendarCode());
        if (baseMapper.deleteByIdIgnoreLogic(id) != 1) {
            throw new BuzzException("删除日历失败");
        }
        return true;
    }

    private void normalize(BaseCalendar entity) {
        if (entity == null) {
            throw new BuzzException("日历不能为空");
        }
        if (entity.getCalendarCode() != null) {
            entity.setCalendarCode(entity.getCalendarCode().trim().toUpperCase(Locale.ROOT));
        }
        if (entity.getEnabled() == null) {
            entity.setEnabled(true);
        }
    }
}
