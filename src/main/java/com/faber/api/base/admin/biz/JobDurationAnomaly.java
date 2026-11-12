package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.mapper.JobLogMapper;
import com.faber.api.base.admin.vo.ret.JobDurationSample;
import com.faber.api.base.admin.vo.ret.JobTimelineBucket;
import com.faber.api.base.admin.vo.ret.JobTimelineEntry;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** 仅使用执行开始前已完成的成功样本，避免历史页面引用未来数据。 */
final class JobDurationAnomaly {
    private JobDurationAnomaly() {}

    static void apply(JobLogMapper mapper, List<JobTimelineEntry> raw, List<JobTimelineEntry> entries,
                      List<JobTimelineBucket> buckets, LocalDateTime dayStart) {
        var candidates = raw.stream().filter(entry -> entry.getJobId() != null && entry.getBeginTime() != null
                && entry.getEndTime() != null && entry.getStatus() != null && Set.of(2, 7, 9).contains(entry.getStatus()) && duration(entry) != null)
                .collect(Collectors.groupingBy(JobTimelineEntry::getJobId));
        for (var group : candidates.entrySet()) {
            var targets = group.getValue();
            targets.sort(Comparator.comparing(JobTimelineEntry::getBeginTime));
            var first = targets.get(0).getBeginTime(); var last = targets.get(targets.size() - 1).getBeginTime();
            var history = new ArrayList<>(mapper.durationHistoryBefore(group.getKey(), first));
            Collections.reverse(history);
            if (first.isBefore(last)) history.addAll(mapper.durationHistoryRange(group.getKey(), first, last));
            var sample = new ArrayDeque<Long>();
            double sum = 0; int cursor = 0;
            for (var target : targets) {
                while (cursor < history.size() && history.get(cursor).getEndTime().isBefore(target.getBeginTime())) {
                    JobDurationSample item = history.get(cursor++);
                    if (item.getDurationMs() == null || item.getDurationMs() < 0) continue;
                    sample.addLast(item.getDurationMs()); sum += item.getDurationMs();
                    if (sample.size() > 20) sum -= sample.removeFirst();
                }
                if (sample.size() >= 5) {
                    double average = sum / sample.size();
                    target.setBaselineDurationMs(Math.round(average));
                    target.setBaselineSamples(sample.size());
                    target.setDurationAnomaly(duration(target) > average * 2);
                }
            }
        }
        var byId = raw.stream().filter(entry -> entry.getId() != null).collect(Collectors.toMap(JobTimelineEntry::getId, entry -> entry, (a, b) -> a));
        var visibleIds = entries.stream().map(JobTimelineEntry::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        for (var entry : entries) {
            var source = byId.get(entry.getId());
            if (source == null) continue;
            entry.setDurationAnomaly(source.isDurationAnomaly());
            entry.setBaselineDurationMs(source.getBaselineDurationMs());
            entry.setBaselineSamples(source.getBaselineSamples());
        }
        var byBucket = new HashMap<String, JobTimelineBucket>();
        for (var bucket : buckets) byBucket.put(bucket.getJobId() + ":" + bucket.getBucket(), bucket);
        for (var entry : raw) {
            if (!entry.isDurationAnomaly() || visibleIds.contains(entry.getId())) continue;
            long seconds = java.time.Duration.between(dayStart, entry.getBeginTime()).getSeconds();
            if (seconds < 0 || seconds >= 86400) continue;
            var bucket = byBucket.get(entry.getJobId() + ":" + seconds / 900);
            if (bucket != null) bucket.setDurationAnomalies(bucket.getDurationAnomalies() + 1);
        }
    }

    private static Long duration(JobTimelineEntry entry) {
        if (entry.getDurationMs() != null) return entry.getDurationMs() < 0 ? null : entry.getDurationMs();
        if (entry.getDuration() == null || entry.getDuration() < 0 || entry.getDuration() > Long.MAX_VALUE / 1000) return null;
        return entry.getDuration() * 1000;
    }
}
