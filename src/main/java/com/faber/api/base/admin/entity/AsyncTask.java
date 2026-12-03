package com.faber.api.base.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.faber.core.annotation.FaModalName;
import com.faber.core.annotation.SqlEquals;
import com.faber.core.bean.BaseUpdEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * BASE-通用异步任务
 */
@FaModalName(name = "BASE-通用异步任务")
@TableName("base_async_task")
@Data
@EqualsAndHashCode(callSuper = false)
public class AsyncTask extends BaseUpdEntity {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @TableId(type = IdType.INPUT)
    private String id;

    @SqlEquals
    private String bizType;

    @SqlEquals
    private String bizId;

    private String taskName;

    private String fileId;

    @SqlEquals
    private String status;

    private Integer total;

    private Integer processed;

    private Integer successCount;

    private Integer failCount;

    private String paramsJson;

    private String resultJson;

    private String errorMsg;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date beginTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date endTime;
}
