package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.vo.ret.JobActivity;
import java.util.*;

/** 每个任务每分钟最多计数一次，区间使用半开边界。 */
final class JobActivityCollector {
    private final Map<String, BitSet> minutes = new LinkedHashMap<>();
    private final Map<String, String> names = new HashMap<>();

    void add(String key, String name, long begin, long end) {
        if (begin >= 86400 || end < 0) return;
        int start = (int) Math.max(0, begin);
        int last = (int) Math.min(86399, Math.max(begin, end - 1));
        if (last < start) return;
        minutes.computeIfAbsent(key, ignored -> new BitSet(1440)).set(start / 60, last / 60 + 1);
        names.putIfAbsent(key, name == null ? key : name);
    }
    List<JobActivity> result() {
        return minutes.entrySet().stream().map(item -> new JobActivity(item.getKey(), names.get(item.getKey()), item.getValue().stream().boxed().toList())).toList();
    }
}
