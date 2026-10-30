package com.faber.config.quartz;

import com.faber.api.base.admin.entity.Job;
import com.faber.core.annotation.FaJob;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.quartz.*;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;

import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.TimeZone;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobTaskTimeZoneTest {
    @FaJob(value = "北京时间任务", timeZone = "Asia/Shanghai")
    public static class BeijingJob implements org.quartz.Job { @Override public void execute(JobExecutionContext context) {} }
    @FaJob("既有任务")
    public static class LegacyJob implements org.quartz.Job { @Override public void execute(JobExecutionContext context) {} }

    private Job config(Class<?> clazz) {
        var job = new Job(); job.setId(37); job.setClazzPath(clazz.getName()); job.setCron("0 10 0 * * ?"); return job;
    }
    private JobTask task(Scheduler scheduler) throws Exception {
        var factory = mock(SchedulerFactoryBean.class); when(factory.getScheduler()).thenReturn(scheduler);
        var task = new JobTask(); var field = JobTask.class.getDeclaredField("schedulerFactoryBean"); field.setAccessible(true); field.set(task, factory); return task;
    }

    @Test void newCronUsesDeclaredBeijingTimeAndOldJobsKeepTheirDefaultTimeZone() throws Exception {
        var scheduler = mock(Scheduler.class); var task = task(scheduler);
        for (Class<?> clazz : new Class<?>[]{BeijingJob.class, LegacyJob.class}) {
            clearInvocations(scheduler); assertTrue(task.startJob(config(clazz)));
            var capture = ArgumentCaptor.forClass(Trigger.class); verify(scheduler).scheduleJob(any(JobDetail.class), capture.capture());
            CronTrigger trigger = assertInstanceOf(CronTrigger.class, capture.getValue());
            assertEquals(clazz == BeijingJob.class ? "Asia/Shanghai" : TimeZone.getDefault().getID(), trigger.getTimeZone().getID());
            if (clazz == BeijingJob.class) {
                trigger = trigger.getTriggerBuilder().startAt(Date.from(Instant.parse("2026-10-30T16:00:00Z"))).build();
                assertEquals(Instant.parse("2026-10-30T16:10:00Z"), trigger.getFireTimeAfter(Date.from(Instant.parse("2026-10-30T16:00:00Z"))).toInstant());
            }
        }
    }

    @Test void editingCronRetainsDeclaredTimeZoneAndExistingMisfirePolicy() throws Exception {
        var scheduler = mock(Scheduler.class); var task = task(scheduler);
        when(scheduler.getJobDetail(any())).thenReturn(JobBuilder.newJob(BeijingJob.class).build());
        assertTrue(task.updateJob(config(BeijingJob.class)));
        @SuppressWarnings("unchecked") ArgumentCaptor<Set<? extends Trigger>> capture = ArgumentCaptor.forClass(Set.class);
        verify(scheduler).scheduleJob(any(JobDetail.class), capture.capture(), eq(true));
        CronTrigger trigger = assertInstanceOf(CronTrigger.class, capture.getValue().iterator().next());
        assertEquals("Asia/Shanghai", trigger.getTimeZone().getID()); assertEquals(CronTrigger.MISFIRE_INSTRUCTION_DO_NOTHING, trigger.getMisfireInstruction());
    }
}
