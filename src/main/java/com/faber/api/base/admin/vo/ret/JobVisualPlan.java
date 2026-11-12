package com.faber.api.base.admin.vo.ret;

import java.util.List;

public record JobVisualPlan(List<Item> items, java.util.Map<String, Double> frequencies, List<JobActivity> activity, Stats stats) {
    public record Stats(long total, int tasks, Integer first, Integer last, Long avgDurationMs, Long maxDurationMs) {}
    public record Item(Integer jobId, String jobName, Integer jobType, String cron, boolean paused,
                       int start, int end, Long durationMs, int count) {}
}
