package com.faber.api.base.admin.biz;

import cn.hutool.core.date.DateUtil;
import com.faber.api.base.admin.flow.RegisteredJobService;
import com.faber.api.base.admin.vo.ret.RegisteredJobVo;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.faber.api.base.admin.entity.Job;
import com.faber.api.base.admin.flow.JobFlowDefinitionValidator;
import com.faber.api.base.admin.flow.JobFlowPreflight;
import com.faber.api.base.admin.flow.JobDefinitionVersions;
import java.util.Collection;
import java.util.Set;
import com.faber.api.base.admin.mapper.JobMapper;
import com.faber.api.base.admin.mapper.JobLogMapper;
import com.faber.api.base.admin.entity.JobLog;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.faber.core.vo.query.QueryParams;
import java.io.Serializable;
import com.faber.config.quartz.JobTask;
import com.faber.core.annotation.FaJob;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.BuzzWarnException;
import com.faber.core.exception.NoDataException;
import com.faber.core.vo.utils.DictOption;
import com.faber.core.web.biz.BaseBiz;
import org.quartz.CronExpression;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 系统定时任务
 *
 * @author Farando
 * @email faberxu@gmail.com
 * @date 2019-08-21 14:48:06
 */
@Service
public class JobBiz extends BaseBiz<JobMapper, Job> {

    @Autowired
    private JobTask jobTask;

    @Autowired private JobLogMapper jobLogMapper;
    @Autowired private JobDefinitionVersions definitionVersions;
    @Autowired private RegisteredJobService registeredJobs;
    @Autowired private CategoryBiz categoryBiz;

    @Override
    public QueryWrapper<Job> parseQuery(QueryParams query) {
        Object category = query.getQuery() == null ? null : query.getQuery().remove("jobCategory");
        QueryWrapper<Job> wrapper;
        try { wrapper = super.parseQuery(query); }
        finally { if (category != null) query.getQuery().put("jobCategory", category); }
        if (category != null && !category.toString().isBlank()) {
            if ("unclassified".equals(category.toString())) wrapper.isNull("category_id");
            else {
                final int id;
                try { id = Integer.parseInt(category.toString()); }
                catch (NumberFormatException e) { throw new BuzzException("分类ID格式错误"); }
                var ids = categoryBiz.findAllChildren(id, com.faber.api.base.admin.enums.CategoryModuleEnum.JOB)
                    .stream().map(com.faber.api.base.admin.entity.Category::getId).toList();
                wrapper.in("category_id", ids);
            }
        }
        return wrapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeCategory(Integer jobId, Integer categoryId) {
        categoryBiz.requireById(categoryId, com.faber.api.base.admin.enums.CategoryModuleEnum.JOB);
        if (!lambdaUpdate().eq(Job::getId, jobId).set(Job::getCategoryId, categoryId).update())
            throw new BuzzException("任务不存在");
    }


    public java.util.List<com.faber.api.base.admin.vo.ret.JobCalendarDay> visualCalendar(String month) {
        java.time.YearMonth value;
        try {
            if (month == null || !month.matches("\\d{4}-\\d{2}")) throw new IllegalArgumentException();
            value = java.time.YearMonth.parse(month);
        } catch (java.time.DateTimeException | IllegalArgumentException e) {
            throw new BuzzException("月份格式应为 yyyy-MM");
        }
        return jobLogMapper.calendar(value.atDay(1).atStartOfDay(), value.plusMonths(1).atDay(1).atStartOfDay());
    }

    /** 窗口内同一任务超过该条数时，改为按 15 分钟分桶聚合。 */
    static final int TIMELINE_AGGREGATE_THRESHOLD = 40;

    public com.faber.api.base.admin.vo.ret.JobTimeline visualTimeline(String date, Integer type, Integer status, String keyword) {
        return visualTimeline(date, type, status, keyword, null, null);
    }

    /**
     * @param windowStart 窗口起点（当天第几秒，含），为空表示 0
     * @param windowEnd   窗口终点（当天第几秒，不含），为空表示 86400；明细与聚合只覆盖窗口，stats 始终按整天
     */
    public com.faber.api.base.admin.vo.ret.JobTimeline visualTimeline(String date, Integer type, Integer status, String keyword,
            Integer windowStart, Integer windowEnd) {
        return visualTimeline(date, type, status, keyword, windowStart, windowEnd, false);
    }

    public com.faber.api.base.admin.vo.ret.JobTimeline visualTimeline(String date, Integer type, Integer status, String keyword,
            Integer windowStart, Integer windowEnd, boolean showAll) {
        java.time.LocalDate day;
        try {
            if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException();
            day = java.time.LocalDate.parse(date);
        } catch (java.time.DateTimeException | IllegalArgumentException e) {
            throw new BuzzException("日期格式应为 yyyy-MM-dd");
        }
        if (type != null && type != 0 && type != 1) throw new BuzzException("任务类型无效");
        if (status != null && java.util.Arrays.stream(com.faber.api.base.admin.enums.JobLogStatusEnum.values())
                .noneMatch(value -> value.getValue().equals(status))) throw new BuzzException("执行结果无效");
        String like = keyword == null || keyword.isBlank() ? null
                : keyword.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        int from = windowStart == null ? 0 : windowStart, to = windowEnd == null ? 86400 : windowEnd;
        if (from < 0 || to > 86400 || from >= to) throw new BuzzException("时间窗口无效");
        java.time.LocalDateTime start = day.atStartOfDay(), end = day.plusDays(1).atStartOfDay();
        java.time.LocalDateTime winStart = start.plusSeconds(from), winEnd = start.plusSeconds(to);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        var heavyJobs = to - from < 3600 ? java.util.List.<Integer>of()
                : jobLogMapper.timelineHeavyJobs(winStart, winEnd, type, status, like, TIMELINE_AGGREGATE_THRESHOLD);
        var buckets = heavyJobs.isEmpty() ? java.util.List.<com.faber.api.base.admin.vo.ret.JobTimelineBucket>of()
                : jobLogMapper.timelineBuckets(winStart, winEnd, type, status, like, heavyJobs);
        var entries = jobLogMapper.timeline(winStart, winEnd, type, status, like, heavyJobs, now);
        for (var entry : entries) {
            var effectiveEnd = java.util.Objects.equals(entry.getStatus(), 1) || java.util.Objects.equals(entry.getStatus(), 3)
                    ? now : entry.getEndTime();
            entry.setCrossDay(entry.getBeginTime().isBefore(start) || (effectiveEnd != null && effectiveEnd.isAfter(end)));
        }
        var frequencies = new java.util.HashMap<String, Double>();
        var zone = java.time.ZoneId.systemDefault();
        for (var entry : entries) if (entry.getCron() != null)
            frequencies.computeIfAbsent(entry.getCron(), cron -> JobVisualPlanService.dailyFrequency(cron, day, zone));
        for (var bucket : buckets) if (bucket.getCron() != null)
            frequencies.computeIfAbsent(bucket.getCron(), cron -> JobVisualPlanService.dailyFrequency(cron, day, zone));
        var tasks = showAll ? baseMapper.selectList(new QueryWrapper<Job>().select("id", "job_name", "job_type", "cron", "status"))
                .stream().filter(job -> type == null || java.util.Objects.equals(type, job.getJobType() == null ? 0 : job.getJobType()))
                .filter(job -> keyword == null || keyword.isBlank() || java.util.Objects.toString(job.getJobName(), "").contains(keyword.trim()))
                .map(job -> new com.faber.api.base.admin.vo.ret.JobTimeline.Task(job.getId(), job.getJobName(), job.getJobType(), job.getCron(), !Boolean.TRUE.equals(job.getStatus())))
                .toList() : java.util.List.<com.faber.api.base.admin.vo.ret.JobTimeline.Task>of();
        for (var task : tasks) if (task.cron() != null)
            frequencies.computeIfAbsent(task.cron(), cron -> JobVisualPlanService.dailyFrequency(cron, day, zone));
        var activityEntries = heavyJobs.isEmpty() ? entries : jobLogMapper.timeline(winStart, winEnd, type, status, like, java.util.List.of(), now);
        JobDurationAnomaly.apply(jobLogMapper, activityEntries, entries, buckets, start);
        var activity = new JobActivityCollector();
        for (var entry : activityEntries) {
            var effectiveEnd = java.util.Objects.equals(entry.getStatus(), 1) || java.util.Objects.equals(entry.getStatus(), 3) ? now : entry.getEndTime();
            long begin = Math.floorDiv(java.time.Duration.between(start, entry.getBeginTime()).toMillis(), 1000);
            long finish = effectiveEnd == null ? begin : Math.floorDiv(java.time.Duration.between(start, effectiveEnd).toMillis() + 999, 1000);
            activity.add(entry.getJobId() == null ? "log:" + entry.getId() : "job:" + entry.getJobId(), entry.getJobName(), begin, finish);
        }
        return new com.faber.api.base.admin.vo.ret.JobTimeline(now, entries, buckets,
                jobLogMapper.timelineStats(start, end, type, status, like), frequencies, tasks, activity.result());
    }

    /** 按已注册任务类的注解分组；下次时间按任务 Cron 和注解时区估算。 */
    public List<com.faber.api.base.admin.vo.ret.JobTimelineGroup> visualGroups() {
        var annotations = new java.util.HashMap<String, FaJob>();
        for (var type : RegisteredJobService.registeredTypes()) annotations.put(type.getName(), type.getAnnotation(FaJob.class));
        var now = new Date();
        return baseMapper.selectList(new QueryWrapper<Job>().select("id", "job_type", "clazz_path", "job_desc", "cron", "status"))
                .stream().map(job -> timelineGroup(job, annotations, now)).toList();
    }

    static com.faber.api.base.admin.vo.ret.JobTimelineGroup timelineGroup(Job job, java.util.Map<String, FaJob> annotations, Date now) {
        var annotation = Integer.valueOf(1).equals(job.getJobType()) ? null : annotations.get(job.getClazzPath());
        String group = annotation == null ? "" : annotation.group().trim();
        Date next = null;
        if (Boolean.TRUE.equals(job.getStatus()) && (Integer.valueOf(1).equals(job.getJobType()) || annotation != null)
                && job.getCron() != null && CronExpression.isValidExpression(job.getCron())) {
            try {
                var cron = new CronExpression(job.getCron());
                if (annotation != null && !annotation.timeZone().isBlank())
                    cron.setTimeZone(java.util.TimeZone.getTimeZone(java.time.ZoneId.of(annotation.timeZone())));
                next = cron.getTimeAfter(now);
            } catch (ParseException | java.time.DateTimeException ignored) { }
        }
        return new com.faber.api.base.admin.vo.ret.JobTimelineGroup(job.getId(), group, next == null ? null : next.toInstant().toString(),
                Integer.valueOf(1).equals(job.getJobType()) ? null : job.getClazzPath(), job.getJobDesc(), job.getStatus());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(Job job) {
        boolean saved = super.save(job);
        if (saved) recordDefinitionVersion(job);
        return saved;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(Job job) {
        if (job.getId() == null || baseMapper.selectOne(new QueryWrapper<Job>().eq("id", job.getId()).last("FOR UPDATE")) == null)
            return false;
        boolean saved = super.updateById(job);
        if (saved && job.isCategoryIdProvided() && job.getCategoryId() == null) {
            lambdaUpdate().eq(Job::getId, job.getId()).set(Job::getCategoryId, null).update();
        }
        if (saved) recordDefinitionVersion(job);
        return saved;
    }

    private void recordDefinitionVersion(Job input) {
        Job saved = baseMapper.selectOne(new QueryWrapper<Job>().eq("id", input.getId()).last("FOR UPDATE"));
        if (saved != null && Integer.valueOf(1).equals(saved.getJobType()))
            input.setCurrentDefinitionVersionId(definitionVersions.ensureCurrent(saved).getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveOrUpdate(Job job) {
        if (job.getId() != null && baseMapper.selectOne(new QueryWrapper<Job>().eq("id", job.getId()).last("FOR UPDATE")) != null)
            return updateById(job);
        return save(job);
    }

    public void validateImportJob(Job job) { saveBefore(job); }

    @Override
    protected void saveBefore(Job job) {
        if (job.getCategoryId() != null) categoryBiz.requireById(job.getCategoryId(), com.faber.api.base.admin.enums.CategoryModuleEnum.JOB);
        Job old = job.getId() == null ? null : getById(job.getId());
        int oldType = old == null || old.getJobType() == null ? 0 : old.getJobType();
        int type = job.getJobType() == null ? oldType : job.getJobType();
        if (type != 0 && type != 1) throw new BuzzException("任务类型无效");
        if (old != null && type != oldType) throw new BuzzException("创建后不能切换任务类型");
        job.setJobType(type);
        if (old == null && job.getStatus() == null) job.setStatus(false);
        if (type == 1) {
            String name = job.getJobName() != null ? job.getJobName() : old == null ? null : old.getJobName();
            if (name == null || name.isBlank() || name.length() > 100) throw new BuzzException("流程名称须为1–100字符");
            String definition = job.getFlowDefinition() != null ? job.getFlowDefinition() : old == null ? null : old.getFlowDefinition();
            JobFlowDefinitionValidator.validate(definition, registeredFlowClasses());
            boolean enabled = old != null && Boolean.TRUE.equals(old.getStatus());
            if (job.getStatus() != null && Boolean.TRUE.equals(job.getStatus()) != enabled)
                throw new BuzzException("请通过启用/暂停调度操作修改流程调度状态");
            if (enabled && job.getCron() != null && !java.util.Objects.equals(job.getCron(), old.getCron()))
                throw new BuzzException("请先暂停调度，再修改Cron");
            String cron = job.getCron() != null ? job.getCron() : old == null ? null : old.getCron();
            if (cron == null || !CronExpression.isValidExpression(cron)) throw new BuzzException("Cron表达式无效");
            job.setFlowDefinition(definition);
            job.setClazzPath(com.faber.config.quartz.JobFlowQuartzJob.class.getName());
            job.setStatus(enabled);
        } else {
            if (job.getFlowDefinition() != null && !job.getFlowDefinition().isBlank()) throw new BuzzException("普通任务不能保存流程定义");
            if (old == null && (job.getClazzPath() == null || job.getClazzPath().isBlank())) throw new BuzzException("请选择任务执行类");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveBatch(Collection<Job> jobs) {
        return saveBatch(jobs, DEFAULT_IMPORT_BATCH_SIZE);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateBatchById(Collection<Job> jobs) {
        return updateBatchById(jobs, DEFAULT_IMPORT_BATCH_SIZE);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveOrUpdateBatch(Collection<Job> jobs) {
        return saveOrUpdateBatch(jobs, DEFAULT_IMPORT_BATCH_SIZE);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveBatch(Collection<Job> jobs, int batchSize) {
        for (Job job : jobs) if (!save(job)) throw new BuzzException("批量保存任务失败");
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateBatchById(Collection<Job> jobs, int batchSize) {
        for (Job job : jobs) if (!updateById(job)) throw new BuzzException("批量更新任务失败");
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveOrUpdateBatch(Collection<Job> jobs, int batchSize) {
        for (Job job : jobs) if (!saveOrUpdate(job)) throw new BuzzException("批量保存任务失败");
        return true;
    }

    private Set<String> registeredFlowClasses() {
        return RegisteredJobService.registeredPaths();
    }

    public JobFlowPreflight preflightFlow(Integer id) {
        Job job = getById(id);
        if (job == null) throw new NoDataException();
        if (!Integer.valueOf(1).equals(job.getJobType())) throw new BuzzException("仅流程任务支持运行前检查");
        return JobFlowPreflight.inspect(job.getId(), job.getJobName(), job.getFlowDefinition(), registeredFlowClasses());
    }

    private void requireOrdinary(Job job) {
        if (Integer.valueOf(1).equals(job.getJobType())) throw new BuzzException("流程任务请使用编排页面的执行入口");
    }

    private void lockAndCheckRemoval(Serializable id) {
        Job removing = baseMapper.selectOne(new QueryWrapper<Job>().eq("id", id).last("FOR UPDATE"));
        if (removing != null && Integer.valueOf(1).equals(removing.getJobType()) && Boolean.TRUE.equals(removing.getStatus()))
            throw new BuzzException("请先暂停流程调度，再删除");
        if (jobLogMapper.selectCount(new QueryWrapper<JobLog>().eq("job_id", id).eq("job_type", 1).in("status", 1, 3, 8)) > 0)
            throw new BuzzException("流程仍有执行中或未确认的运行，不能删除");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Serializable id) { lockAndCheckRemoval(id); return super.removeById(id); }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeBatchByIds(List<Serializable> ids) {
        if (ids == null || ids.isEmpty()) return;
        ids.stream().sorted(Comparator.comparing(Object::toString)).forEach(this::lockAndCheckRemoval);
        super.removeBatchByIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removePerById(Serializable id) { lockAndCheckRemoval(id); super.removePerById(id); }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removePerByIds(Collection<? extends Serializable> ids) {
        if (ids == null || ids.isEmpty()) return;
        ids.stream().sorted(Comparator.comparing(Object::toString)).forEach(this::lockAndCheckRemoval);
        super.removePerByIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removePerBatchByIds(List<Serializable> ids) { removePerByIds(ids); }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeByQuery(QueryParams query) {
        if (count(getQueryWrapper(query)) > 1000) throw new BuzzException("删除数据超过1000条，请使用批量删除");
        removeBatchByIds(list(parseQuery(query)).stream().map(job -> (Serializable) job.getId()).toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeMine() {
        removeBatchByIds(list(new QueryWrapper<Job>().eq("crt_user", getCurrentUserId())).stream().map(job -> (Serializable) job.getId()).toList());
    }

    public void runOneTime(Long id) {
        Job job = getById(id);
        if (job == null) {
            throw new NoDataException();
        }
        requireOrdinary(job);
        jobTask.runTaskImmediately(job);
    }

    @Transactional(rollbackFor = Exception.class)
    public void startJob(Integer id) {
        Job job = baseMapper.selectOne(new QueryWrapper<Job>().eq("id", id).last("FOR UPDATE"));
        if (job == null) {
            throw new NoDataException();
        }
        if (Integer.valueOf(1).equals(job.getJobType())) {
            JobFlowDefinitionValidator.validate(job.getFlowDefinition(), registeredFlowClasses());
            if (job.getCron() == null || !CronExpression.isValidExpression(job.getCron())) throw new BuzzException("Cron表达式无效");
        }
        if (!jobTask.startJob(job)) throw new BuzzException("启用调度失败，请检查Cron及调度器状态");
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) jobTask.remove(job);
            }
        });
        Job patch = new Job(); patch.setDetailLogEnabled(null); patch.setId(id); patch.setStatus(true);
        if (baseMapper.updateById(patch) != 1)
            throw new BuzzException("更新调度状态失败");
    }

    @Transactional(rollbackFor = Exception.class)
    public void endJob(Integer id) {
        Job job = baseMapper.selectOne(new QueryWrapper<Job>().eq("id", id).last("FOR UPDATE"));
        if (job == null) {
            throw new NoDataException();
        }

        boolean registered = jobTask.checkJob(job);
        if (registered && !jobTask.remove(job)) throw new BuzzException("暂停调度失败，请重试");
        if (registered) org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) jobTask.startJob(job);
            }
        });
        Job patch = new Job(); patch.setDetailLogEnabled(null); patch.setId(id); patch.setStatus(false);
        if (baseMapper.updateById(patch) != 1)
            throw new BuzzException("更新调度状态失败");
    }

    public List<String> quartzLatest(String cron, Integer times) {
        if (times == null || times <= 0 || times > 20) {
            throw new BuzzWarnException("预览次数必须在 1 到 20 之间");
        }
        if (StrUtil.isBlank(cron)) {
            throw new BuzzWarnException("Cron 表达式不能为空");
        }

        final CronExpression cronExpression;
        try {
            cronExpression = new CronExpression(cron.trim());
        } catch (ParseException e) {
            throw new BuzzWarnException("Cron 表达式格式错误：" + e.getMessage());
        }
        List<String> nextFireTimes = new ArrayList<>();
        Date date = new Date();
        for (int i = 0; i < times; i++) {
            date = cronExpression.getNextValidTimeAfter(date);
            if (date == null) break;
            nextFireTimes.add(DateUtil.formatDateTime(date));
        }
        return nextFireTimes;
    }

    public List<Job> getStartUpJobs() {
        return lambdaQuery().eq(Job::getStatus, true).list();
    }

    public List<RegisteredJobVo> getRegisteredJobs() { return registeredJobs.catalog(); }

    public List<DictOption<String>> getAllJobs() {
        return RegisteredJobService.registeredTypes()
                .stream()
                .map(clazz -> new DictOption<String>(clazz.getName(), clazz.getAnnotation(FaJob.class).value()))
                .sorted(Comparator.comparing(DictOption::getLabel))
                .collect(Collectors.toList());
    }

    public List<DictOption<String>> getIdleJobs() {
        List<Job> activeJobs = lambdaQuery().list();
        return RegisteredJobService.registeredTypes()
                .stream()
                .filter(i -> activeJobs.stream().noneMatch(j -> ObjUtil.equals(j.getClazzPath(), i.getName())))
                .map(clazz -> new DictOption<String>(clazz.getName(), clazz.getAnnotation(FaJob.class).value()))
                .sorted(Comparator.comparing(DictOption::getLabel))
                .collect(Collectors.toList());
    }

}
