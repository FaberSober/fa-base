package com.faber.api.base.admin.biz;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.annotation.ExcelIgnore;
import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.faber.api.base.admin.entity.Job;
import com.faber.api.base.admin.flow.RegisteredJobService;
import com.faber.core.annotation.FaModalName;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaExcelUtils;
import com.faber.core.vo.query.QueryParams;
import jakarta.annotation.Resource;
import lombok.Data;
import org.quartz.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.File;
import java.io.IOException;
import java.util.*;

@Service
public class JobImportService {
    private static final int MAX_ROWS = 5000;
    @Resource private JobBiz jobs;
    @Data @FaModalName(name = "定时任务配置")
    public static class Row {
        @ExcelProperty("任务名称") private String jobName;
        @ExcelProperty("任务类型:0普通/1流程") private String jobType;
        @ExcelProperty("cron表达式") private String cron;
        @ExcelProperty("任务执行方法") private String clazzPath;
        @ExcelProperty("当前流程定义JSON（仅流程任务）") private String flowDefinition;
        @ExcelProperty("任务描述") private String jobDesc;
        @ExcelProperty("记录详细日志:true/false") private String detailLogEnabled;
        @ExcelIgnore private int rowNumber;
    }
    @Data public static class ErrorRow {
        private final int rowNumber;
        private final String jobName;
        private final String message;
    }
    @Data public static class Preview {
        private int totalCount;
        private int validCount;
        private int errorCount;
        private List<ErrorRow> errors = new ArrayList<>();
        @com.fasterxml.jackson.annotation.JsonIgnore private List<Job> candidates = new ArrayList<>();
    }
    public void template() throws IOException { FaExcelUtils.sendFileExcel(Row.class, List.of()); }
    public void export(QueryParams query) throws IOException {
        List<Row> rows = jobs.list(query).stream().map(job -> {
            Row row = new Row();
            row.setJobName(job.getJobName()); row.setJobType(String.valueOf(job.getJobType() == null ? 0 : job.getJobType()));
            row.setCron(job.getCron()); row.setClazzPath(job.getJobType() != null && job.getJobType() == 1 ? "" : job.getClazzPath());
            row.setFlowDefinition(job.getFlowDefinition()); row.setJobDesc(job.getJobDesc());
            row.setDetailLogEnabled(String.valueOf(Boolean.TRUE.equals(job.getDetailLogEnabled())));
            return row;
        }).toList();
        FaExcelUtils.sendFileExcel(Row.class, rows);
    }
    public Preview preview(String fileId) {
        if (fileId == null || fileId.isBlank()) throw new BuzzException("导入文件不能为空");
        File file = jobs.getFileById(fileId);
        if (file == null || !file.isFile() || file.length() <= 0 || file.length() > 10 * 1024 * 1024)
            throw new BuzzException("导入文件不存在或大小超过10MB");
        List<Row> rows = new ArrayList<>();
        try {
            EasyExcel.read(file, Row.class, new AnalysisEventListener<Row>() {
                @Override public void invoke(Row row, AnalysisContext context) {
                    if (rows.size() >= MAX_ROWS) throw new BuzzException("单次最多导入" + MAX_ROWS + "行");
                    row.setRowNumber(context.readRowHolder().getRowIndex() + 1); rows.add(row);
                }
                @Override public void doAfterAllAnalysed(AnalysisContext context) { }
            }).sheet().doRead();
        } catch (BuzzException e) { throw e; }
        catch (Exception e) { throw new BuzzException("文件读取失败，请使用定时任务导入模板"); }
        if (rows.isEmpty()) throw new BuzzException("导入文件没有可用数据");
        Set<String> names = new HashSet<>();
        jobs.lambdaQuery().list().forEach(job -> { if (job.getJobName() != null) names.add(job.getJobName().trim()); });
        Set<String> classes = RegisteredJobService.registeredPaths();
        Preview result = new Preview(); result.setTotalCount(rows.size());
        for (Row row : rows) {
            try {
                Job job = new Job();
                String name = row.getJobName() == null ? "" : row.getJobName().trim();
                if (name.isEmpty() || name.length() > 100) throw new BuzzException("任务名称须为1–100字符");
                if (!names.add(name)) throw new BuzzException("任务名称已存在或在文件中重复");
                String type = row.getJobType() == null ? "" : row.getJobType().trim();
                if (!type.equals("0") && !type.equals("1")) throw new BuzzException("任务类型须为0或1");
                if (row.getCron() == null || !CronExpression.isValidExpression(row.getCron().trim())) throw new BuzzException("Cron表达式无效");
                String detail = row.getDetailLogEnabled() == null ? "" : row.getDetailLogEnabled().trim();
                if (!detail.isEmpty() && !detail.equalsIgnoreCase("true") && !detail.equalsIgnoreCase("false")) throw new BuzzException("记录详细日志须为true或false");
                job.setJobName(name); job.setJobType(Integer.valueOf(type)); job.setCron(row.getCron().trim());
                job.setClazzPath(row.getClazzPath() == null ? null : row.getClazzPath().trim());
                job.setFlowDefinition(row.getFlowDefinition()); job.setJobDesc(row.getJobDesc());
                job.setDetailLogEnabled(Boolean.parseBoolean(detail)); job.setStatus(false);
                if (job.getJobType() == 0 && !classes.contains(job.getClazzPath())) throw new BuzzException("任务执行类未注册");
                jobs.validateImportJob(job);
                result.getCandidates().add(job);
            } catch (Exception e) { result.getErrors().add(new ErrorRow(row.getRowNumber(), row.getJobName(), e.getMessage())); }
        }
        result.setValidCount(result.getCandidates().size()); result.setErrorCount(result.getErrors().size()); return result;
    }
    @Transactional(rollbackFor = Exception.class)
    public int commit(String fileId) {
        Preview plan = preview(fileId);
        if (plan.getErrorCount() > 0) throw new BuzzException("导入文件存在校验错误，请修正后重新预览");
        jobs.saveBatch(plan.getCandidates());
        return plan.getValidCount();
    }
}
