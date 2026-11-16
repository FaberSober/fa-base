package com.faber.api.base.admin.vo.ret;

public record JobTimelineGroup(Integer id, String group, String nextFireTime, String clazzPath, String jobDesc, Boolean status) {}
