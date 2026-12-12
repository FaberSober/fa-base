package com.faber.api.base.telemetry.entity;

import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 按自然日、租户和用户汇总，未归属租户和匿名用户用 ~ 标识。 */
@Data
@TableName("base_stat_api_daily")
public class StatApiDaily {

    @ExcelProperty("ID")
    @TableId(type = IdType.AUTO)
    private Long id;

    @ExcelProperty("统计日期")
    private LocalDate statDate;

    @ExcelProperty("租户ID")
    private String tenantId;

    @ExcelProperty("用户ID")
    private String userId;

    @ExcelProperty("调用总次数")
    private Long totalCount;

    @ExcelProperty("成功次数")
    private Long successCount;

    @ExcelProperty("失败次数")
    private Long failCount;

    @ExcelProperty("总耗时（毫秒）")
    private Long totalDuration;

    @ExcelProperty("最大耗时（毫秒）")
    private Long maxDuration;

    @ExcelProperty("创建时间")
    private LocalDateTime crtTime;

    @ExcelProperty("更新时间")
    private LocalDateTime updTime;
}
