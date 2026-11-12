package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.mapper.JobLogMapper;
import com.faber.api.base.admin.vo.ret.JobDurationSample;
import com.faber.api.base.admin.vo.ret.JobTimelineBucket;
import com.faber.api.base.admin.vo.ret.JobTimelineEntry;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobDurationAnomalyTest {
    private static JobDurationSample sample(LocalDateTime end, long duration) {
        var value = new JobDurationSample(); value.setEndTime(end); value.setDurationMs(duration); return value;
    }
    private static JobTimelineEntry entry(int id, LocalDateTime begin, long duration, int status) {
        var value = new JobTimelineEntry(); value.setId(id); value.setJobId(7); value.setBeginTime(begin);
        value.setEndTime(begin.plusSeconds(1)); value.setDurationMs(duration); value.setStatus(status); return value;
    }
    @Test void evaluatesHistoricalBaselineAndCountsOnlyHiddenAggregatedRecords() {
        var mapper = mock(JobLogMapper.class); var day = LocalDateTime.of(2026, 11, 11, 0, 0);
        var first = day.plusHours(12); var one = entry(1, first, 2001, 9);
        var equal = entry(2, first.plusSeconds(30), 2000, 2);
        var hidden = entry(3, first.plusMinutes(1), 3000, 2);
        var running = entry(4, first.plusMinutes(2), 99999, 1);
        var samples = new ArrayList<JobDurationSample>();
        for (int i = 0; i < 5; i++) samples.add(sample(first.minusSeconds(i + 1), 1000));
        when(mapper.durationHistoryBefore(7, first)).thenReturn(samples);
        when(mapper.durationHistoryRange(7, first, hidden.getBeginTime())).thenReturn(List.of());
        var bucket = new JobTimelineBucket(); bucket.setJobId(7); bucket.setBucket(48);
        JobDurationAnomaly.apply(mapper, List.of(one, equal, hidden, running), List.of(one, equal, running), List.of(bucket), day);
        assertTrue(one.isDurationAnomaly()); assertEquals(1000L, one.getBaselineDurationMs()); assertEquals(5, one.getBaselineSamples());
        assertFalse(equal.isDurationAnomaly()); assertFalse(running.isDurationAnomaly());
        assertEquals(1, bucket.getDurationAnomalies());
    }
    @Test void insufficientSamplesAndFutureCompletionsDoNotCreateAnomalies() {
        var mapper = mock(JobLogMapper.class); var day = LocalDateTime.of(2026, 11, 11, 0, 0);
        var first = day.plusHours(8); var target = entry(1, first, 100000, 2);
        var later = entry(2, first.plusMinutes(1), 100000, 2);
        when(mapper.durationHistoryBefore(7, first)).thenReturn(List.of(sample(first.minusSeconds(1), 1000), sample(first.minusSeconds(2), 1000), sample(first.minusSeconds(3), 1000), sample(first.minusSeconds(4), 1000)));
        when(mapper.durationHistoryRange(7, first, later.getBeginTime())).thenReturn(List.of(sample(first, 1000)));
        JobDurationAnomaly.apply(mapper, List.of(target, later), List.of(target, later), List.of(), day);
        assertFalse(target.isDurationAnomaly()); assertNull(target.getBaselineDurationMs());
        assertTrue(later.isDurationAnomaly()); assertEquals(5, later.getBaselineSamples());
    }
    @Test void laterBaselineKeepsOnlyTheTwentyMostRecentCompletedSamples() {
        var mapper = mock(JobLogMapper.class); var day = LocalDateTime.of(2026, 11, 11, 0, 0);
        var first = day.plusHours(8); var initial = entry(1, first, 1000, 2);
        var target = entry(2, first.plusMinutes(30), 4000, 2);
        var previous = new ArrayList<JobDurationSample>();
        for (int i = 1; i <= 5; i++) previous.add(sample(first.minusSeconds(i), 1000));
        var laterSamples = new ArrayList<JobDurationSample>();
        for (int i = 1; i <= 20; i++) laterSamples.add(sample(first.plusSeconds(i), 2000));
        when(mapper.durationHistoryBefore(7, first)).thenReturn(previous);
        when(mapper.durationHistoryRange(7, first, target.getBeginTime())).thenReturn(laterSamples);
        JobDurationAnomaly.apply(mapper, List.of(initial, target), List.of(initial, target), List.of(), day);
        assertEquals(20, target.getBaselineSamples()); assertEquals(2000L, target.getBaselineDurationMs());
        assertFalse(target.isDurationAnomaly());
    }

}
