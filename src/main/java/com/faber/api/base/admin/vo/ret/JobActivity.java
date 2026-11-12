package com.faber.api.base.admin.vo.ret;

import java.util.List;

/** 单个任务有执行或计划的分钟，0 至 1439。 */
public record JobActivity(String key, String name, List<Integer> minutes) {}
