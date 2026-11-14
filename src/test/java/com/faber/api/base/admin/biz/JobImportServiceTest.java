package com.faber.api.base.admin.biz;

import com.alibaba.excel.EasyExcel;
import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobImportServiceTest {
    @TempDir Path dir;
    @Test void validatesRowsAndRefusesPartialCommit() {
        JobBiz jobs = mock(JobBiz.class, RETURNS_DEEP_STUBS);
        when(jobs.lambdaQuery().list()).thenReturn(List.of());
        JobImportService service = new JobImportService();
        ReflectionTestUtils.setField(service, "jobs", jobs);
        var valid = row("任务", "0 * * * * ?");
        var duplicate = row("任务", "0 * * * * ?");
        var invalid = row("错误", "invalid");
        Path file = dir.resolve("jobs.xlsx");
        EasyExcel.write(file.toFile(), JobImportService.Row.class).sheet().doWrite(List.of(valid, duplicate, invalid));
        when(jobs.getFileById("file")).thenReturn(file.toFile());
        var preview = service.preview("file");
        assertEquals(3, preview.getTotalCount());
        assertEquals(1, preview.getValidCount());
        assertEquals(2, preview.getErrorCount());
        assertFalse(preview.getCandidates().get(0).getStatus());
        assertThrows(BuzzException.class, () -> service.commit("file"));
        verify(jobs, never()).saveBatch(anyCollection());
    }
    @Test void validatesFlowDefinitionBeforeImport() {
        JobBiz jobs = mock(JobBiz.class, RETURNS_DEEP_STUBS);
        when(jobs.lambdaQuery().list()).thenReturn(List.of());
        doCallRealMethod().when(jobs).validateImportJob(any());
        doCallRealMethod().when(jobs).saveBefore(any());
        JobImportService service = new JobImportService();
        ReflectionTestUtils.setField(service, "jobs", jobs);
        var flow = row("流程", "0 * * * * ?");
        flow.setJobType("1");
        flow.setFlowDefinition("{\"schemaVersion\":1,\"name\":\"流程\",\"maxConcurrency\":1,\"nodes\":[{\"id\":\"a\",\"name\":\"任务\",\"clazzPath\":\"com.faber.config.quartz.customer.JobDemo1\",\"position\":{\"x\":0,\"y\":0}}],\"edges\":[]}");
        var bad = row("错误流程", "0 * * * * ?");
        bad.setJobType("1"); bad.setFlowDefinition("{}");
        Path file = dir.resolve("flows.xlsx");
        EasyExcel.write(file.toFile(), JobImportService.Row.class).sheet().doWrite(List.of(flow, bad));
        when(jobs.getFileById("flow")).thenReturn(file.toFile());
        var preview = service.preview("flow");
        assertEquals(1, preview.getValidCount());
        assertEquals(1, preview.getErrorCount());
        assertFalse(preview.getCandidates().get(0).getStatus());
    }
    private JobImportService.Row row(String name, String cron) {
        var row = new JobImportService.Row();
        row.setJobName(name); row.setJobType("0"); row.setCron(cron);
        row.setClazzPath("com.faber.config.quartz.customer.JobDemo1");
        return row;
    }
}
