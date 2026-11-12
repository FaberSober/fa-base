package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.entity.Job;
import com.faber.api.base.admin.mapper.JobLogMapper;
import com.faber.api.base.admin.mapper.JobMapper;
import com.faber.api.base.admin.vo.ret.JobVisualPlan;
import com.faber.core.exception.BuzzException;
import org.quartz.CronExpression;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class JobVisualPlanService {
    private final JobMapper jobs;
    private final JobLogMapper logs;
    public JobVisualPlanService(JobMapper jobs, JobLogMapper logs) { this.jobs = jobs; this.logs = logs; }

    private LocalDate parseDate(String date) {
        try {
            if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException();
            return LocalDate.parse(date);
        } catch (DateTimeException | IllegalArgumentException e) { throw new BuzzException("日期格式应为 yyyy-MM-dd"); }
    }

    public JobVisualPlan plan(String date, Integer type, String keyword) {
        var day = parseDate(date);
        if (type != null && type != 0 && type != 1) throw new BuzzException("任务类型无效");
        var now = Instant.now(); var zone = ZoneId.systemDefault();
        var result = new ArrayList<JobVisualPlan.Item>();
        var frequencies = new HashMap<String, Double>();
        var activity = new JobActivityCollector();
        long total = 0, knownCount = 0;
        double weightedDuration = 0;
        int taskCount = 0;
        Integer first = null, last = null;
        Long maxDuration = null;
        for (var job : jobs.selectList(null)) {
            if (!Boolean.TRUE.equals(job.getStatus())) continue;
            if (type != null && !Objects.equals(type, job.getJobType() == null ? 0 : job.getJobType())) continue;
            if (keyword != null && !keyword.isBlank() && !Objects.toString(job.getJobName(), "").contains(keyword.trim())) continue;
            var points = points(job, day, now, zone);
            if (points.isEmpty()) continue;
            frequencies.computeIfAbsent(job.getCron(), cron -> dailyFrequency(cron, day, zone));
            Long duration = logs.recentSuccessAverage(job.getId());
            taskCount++; total += points.size();
            for (int second : points) {
                first = first == null ? second : Math.min(first, second);
                last = last == null ? second : Math.max(last, second);
            }
            if (duration != null && duration >= 0) {
                knownCount += points.size(); weightedDuration += (double) duration * points.size();
                maxDuration = maxDuration == null ? duration : Math.max(maxDuration, duration);
            }
            long durationSeconds = duration == null ? 0 : Math.min(86400, Math.max(0, (long) Math.ceil(duration / 1000.0)));
            for (int second : points) activity.add("job:" + job.getId(), job.getJobName(), second, second + durationSeconds);
            int[] counts = new int[96];
            for (int second : points) counts[Math.min(95, second / 900)]++;
            if (points.size() > 2000) {
                for (int i = 0; i < counts.length; i++) if (counts[i] > 0)
                    result.add(item(job, i * 900, (i + 1) * 900, duration, counts[i]));
            } else for (int second : points) result.add(item(job, second, second, duration, 1));
        }
        return new JobVisualPlan(result, frequencies, activity.result(),
                new JobVisualPlan.Stats(total, taskCount, first, last, knownCount == 0 ? null : Math.round(weightedDuration / knownCount), maxDuration));
    }

    private static JobVisualPlan.Item item(Job job, int start, int end, Long duration, int count) {
        return new JobVisualPlan.Item(job.getId(), job.getJobName(), job.getJobType(), job.getCron(), !Boolean.TRUE.equals(job.getStatus()), start, end, duration, count);
    }

    static List<Integer> points(Job job, LocalDate day, Instant now, ZoneId zone) {
        var result = new ArrayList<Integer>();
        var start = day.atStartOfDay(zone).toInstant(); var end = day.plusDays(1).atStartOfDay(zone).toInstant();
        if (!end.isAfter(now) || job.getCron() == null || !CronExpression.isValidExpression(job.getCron())) return result;
        try {
            var cron = new CronExpression(job.getCron()); cron.setTimeZone(TimeZone.getTimeZone(zone));
            var cursor = Date.from(start.isAfter(now) ? start.minusMillis(1) : now);
            var seconds = cronSeconds(job.getCron());
            for (var next = cron.getTimeAfter(cursor); next != null && next.toInstant().isBefore(end); ) {
                if (seconds == null) {
                    result.add(next.toInstant().atZone(zone).toLocalTime().toSecondOfDay());
                    next = cron.getTimeAfter(next);
                    continue;
                }
                // Quartz 决定有效分钟；该分钟内的触发秒由 Cron 的秒字段展开。
                var minute = next.toInstant().atZone(zone).truncatedTo(ChronoUnit.MINUTES).toInstant();
                for (int second : seconds) {
                    var instant = minute.plusSeconds(second);
                    if (!instant.isBefore(next.toInstant()) && instant.isBefore(end))
                        result.add(instant.atZone(zone).toLocalTime().toSecondOfDay());
                }
                next = cron.getTimeAfter(Date.from(minute.plusSeconds(59)));
            }
        } catch (java.text.ParseException ignored) { /* 旧数据中的无效表达式不阻断其他任务。 */ }
        return result;
    }

    /** 以所选日期开始的 30 个自然日估算计划日均次数。 */
    static Double dailyFrequency(String expression, LocalDate day, ZoneId zone) {
        if (expression == null || !CronExpression.isValidExpression(expression)) return null;
        try {
            var cron = new CronExpression(expression); cron.setTimeZone(TimeZone.getTimeZone(zone));
            var start = day.atStartOfDay(zone).toInstant();
            var end = day.plusDays(30).atStartOfDay(zone).toInstant();
            var seconds = cronSeconds(expression);
            long count = 0;
            for (var next = cron.getTimeAfter(Date.from(start.minusMillis(1))); next != null && next.toInstant().isBefore(end); ) {
                if (seconds == null) { count++; next = cron.getTimeAfter(next); continue; }
                var minute = next.toInstant().atZone(zone).truncatedTo(ChronoUnit.MINUTES).toInstant();
                for (int second : seconds) {
                    var instant = minute.plusSeconds(second);
                    if (!instant.isBefore(next.toInstant()) && instant.isBefore(end)) count++;
                }
                next = cron.getTimeAfter(Date.from(minute.plusSeconds(59)));
            }
            return count / 30.0;
        } catch (java.text.ParseException e) { return null; }
    }

    /** 未识别的秒字段回退到逐次 Quartz 计算。 */
    private static List<Integer> cronSeconds(String expression) {
        try {
            var values = new TreeSet<Integer>();
            for (var part : expression.trim().split("\\s+")[0].split(",")) {
                var stepParts = part.split("/", -1);
                if (stepParts.length > 2) return null;
                int step = stepParts.length == 2 ? Integer.parseInt(stepParts[1]) : 1;
                if (step <= 0) return null;
                var range = stepParts[0];
                int first, last;
                if (range.equals("*")) { first = 0; last = 59; }
                else if (range.contains("-")) {
                    var bounds = range.split("-", -1);
                    if (bounds.length != 2) return null;
                    first = Integer.parseInt(bounds[0]); last = Integer.parseInt(bounds[1]);
                } else { first = Integer.parseInt(range); last = stepParts.length == 2 ? 59 : first; }
                if (first < 0 || last > 59 || first > last) return null;
                for (int second = first; second <= last; second += step) values.add(second);
            }
            return new ArrayList<>(values);
        } catch (RuntimeException e) { return null; }
    }

    /** 仅日期字段限制了可运行日期的 Cron 产生计划角标。 */
    static boolean hasSpecialDates(String expression) {
        if (expression == null || !CronExpression.isValidExpression(expression)) return false;
        var fields = expression.trim().toUpperCase(Locale.ROOT).split("\\s+");
        return !coversAll(fields[3], 1, 31, null) || !coversAll(fields[4], 1, 12, "JAN FEB MAR APR MAY JUN JUL AUG SEP OCT NOV DEC")
                || !coversAll(fields[5], 1, 7, "SUN MON TUE WED THU FRI SAT") || (fields.length > 6 && !fields[6].equals("*"));
    }

    private static boolean coversAll(String expression, int min, int max, String labels) {
        if (expression.equals("?") || expression.equals("*")) return true;
        var names = labels == null ? new String[0] : labels.split(" ");
        for (int i = 0; i < names.length; i++) expression = expression.replace(names[i], Integer.toString(min + i));
        var values = new BitSet(max + 1);
        try {
            for (String part : expression.split(",")) {
                var stepParts = part.split("/", -1);
                if (stepParts.length > 2) return false;
                int step = stepParts.length == 2 ? Integer.parseInt(stepParts[1]) : 1;
                if (step <= 0) return false;
                int from, to;
                if (stepParts[0].equals("*")) { from = min; to = max; }
                else if (stepParts[0].contains("-")) {
                    var bounds = stepParts[0].split("-", -1);
                    if (bounds.length != 2) return false;
                    from = Integer.parseInt(bounds[0]); to = Integer.parseInt(bounds[1]);
                } else { from = Integer.parseInt(stepParts[0]); to = stepParts.length == 2 ? max : from; }
                if (from < min || to > max || from > to) return false;
                for (long value = from; value <= to; value += step) values.set((int) value);
            }
            return values.nextClearBit(min) > max;
        } catch (NumberFormatException ex) { return false; }
    }

    private YearMonth parseMonth(String month) {
        YearMonth value;
        try {
            if (month == null || !month.matches("\\d{4}-\\d{2}")) throw new IllegalArgumentException();
            value = YearMonth.parse(month);
        } catch (DateTimeException | IllegalArgumentException e) { throw new BuzzException("月份格式应为 yyyy-MM"); }
        return value;
    }

    public record DailyPlanCount(LocalDate date, long total) {}

    public List<DailyPlanCount> monthlyCounts(String month) {
        var value = parseMonth(month); var zone = ZoneId.systemDefault(); var now = Instant.now();
        return monthlyCounts(value, jobs.selectList(null), now, zone);
    }

    static List<DailyPlanCount> monthlyCounts(YearMonth month, List<Job> jobs, Instant now, ZoneId zone) {
        var result = new ArrayList<DailyPlanCount>();
        var today = now.atZone(zone).toLocalDate();
        for (int i = 1; i <= month.lengthOfMonth(); i++) {
            var day = month.atDay(i);
            if (day.isBefore(today)) continue;
            long total = 0;
            for (var job : jobs) if (Boolean.TRUE.equals(job.getStatus())) total += countPoints(job, day, now, zone);
            result.add(new DailyPlanCount(day, total));
        }
        return result;
    }

    private static long countPoints(Job job, LocalDate day, Instant now, ZoneId zone) {
        var expression = job.getCron();
        if (expression == null || !CronExpression.isValidExpression(expression)) return 0;
        var start = day.atStartOfDay(zone).toInstant(); var end = day.plusDays(1).atStartOfDay(zone).toInstant();
        try {
            var cron = new CronExpression(expression); cron.setTimeZone(TimeZone.getTimeZone(zone));
            var seconds = cronSeconds(expression); long count = 0;
            for (var next = cron.getTimeAfter(Date.from(start.isAfter(now) ? start.minusMillis(1) : now)); next != null && next.toInstant().isBefore(end); ) {
                if (seconds == null) { count++; next = cron.getTimeAfter(next); continue; }
                var minute = next.toInstant().atZone(zone).truncatedTo(ChronoUnit.MINUTES).toInstant();
                for (int second : seconds) {
                    var instant = minute.plusSeconds(second);
                    if (!instant.isBefore(next.toInstant()) && instant.isBefore(end)) count++;
                }
                next = cron.getTimeAfter(Date.from(minute.plusSeconds(59)));
            }
            return count;
        } catch (java.text.ParseException ignored) { return 0; }
    }

    public List<LocalDate> calendar(String month) {
        YearMonth value = parseMonth(month);
        var zone = ZoneId.systemDefault(); var now = Instant.now(); var result = new TreeSet<LocalDate>();
        for (var job : jobs.selectList(null)) {
            if (!Boolean.TRUE.equals(job.getStatus())) continue;
            if (!hasSpecialDates(job.getCron())) continue;
            try {
                var cron = new CronExpression(job.getCron()); cron.setTimeZone(TimeZone.getTimeZone(zone));
                for (int i = 1; i <= value.lengthOfMonth(); i++) {
                    var day = value.atDay(i); var start = day.atStartOfDay(zone).toInstant(); var end = day.plusDays(1).atStartOfDay(zone).toInstant();
                    if (!end.isAfter(now)) continue;
                    var next = cron.getTimeAfter(Date.from(start.isAfter(now) ? start.minusMillis(1) : now));
                    if (next != null && next.toInstant().isBefore(end)) result.add(day);
                }
            } catch (java.text.ParseException ignored) { /* 跳过无效的历史表达式。 */ }
        }
        return List.copyOf(result);
    }
}
