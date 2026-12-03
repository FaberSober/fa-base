package com.faber.api.base.admin.biz;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.faber.api.base.admin.entity.AsyncTask;
import com.faber.api.base.admin.mapper.AsyncTaskMapper;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.exception.BuzzException;
import com.faber.core.service.SocketTaskProgressService;
import com.faber.core.vo.msg.TableRet;
import com.faber.core.vo.socket.SocketTaskVo;
import com.faber.core.web.biz.BaseBiz;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Objects;

/**
 * BASE-通用异步任务业务
 */
@Service
public class AsyncTaskBiz extends BaseBiz<AsyncTaskMapper, AsyncTask> {

    private static final int MAX_ERROR_LEN = 1000;

    @Autowired(required = false)
    private SocketTaskProgressService socketTaskProgressService;

    /**
     * 创建通用异步任务记录（初始状态 PENDING）。
     */
    public AsyncTask createTask(String bizType, String bizId, String taskName, String fileId, String paramsJson) {
        if (bizType == null || bizType.isBlank()) {
            throw new BuzzException("任务业务类型不能为空");
        }
        if (taskName == null || taskName.isBlank()) {
            throw new BuzzException("任务名称不能为空");
        }
        AsyncTask task = new AsyncTask();
        task.setId(IdUtil.fastSimpleUUID());
        task.setBizType(bizType.strip());
        task.setBizId(bizId == null || bizId.isBlank() ? null : bizId.strip());
        task.setTaskName(taskName.strip().substring(0, Math.min(taskName.strip().length(), 255)));
        task.setFileId(fileId == null || fileId.isBlank() ? null : fileId.strip());
        task.setStatus(AsyncTask.STATUS_PENDING);
        task.setTotal(0);
        task.setProcessed(0);
        task.setSuccessCount(0);
        task.setFailCount(0);
        task.setParamsJson(paramsJson);
        baseMapper.insert(task);
        return task;
    }

    /**
     * 标记任务开始并推送初始进度。
     */
    public AsyncTask startTask(String taskId, int total) {
        AsyncTask task = requireTask(taskId);
        int safeTotal = Math.max(0, total);
        Date now = new Date();
        task.setStatus(AsyncTask.STATUS_RUNNING);
        task.setTotal(safeTotal);
        task.setBeginTime(now);
        baseMapper.updateById(task);
        pushProgress(task, "RUNNING", null);
        return task;
    }

    /**
     * 更新任务处理进度并推送 WebSocket 进度。
     */
    public AsyncTask updateProgress(String taskId, int processed, int successCount, int failCount, String message) {
        AsyncTask task = requireTask(taskId);
        task.setProcessed(Math.max(0, processed));
        task.setSuccessCount(Math.max(0, successCount));
        task.setFailCount(Math.max(0, failCount));
        baseMapper.updateById(task);
        pushProgress(task, "RUNNING", message);
        return task;
    }

    /**
     * 标记任务成功完成并推送 COMPLETED 状态。
     */
    public AsyncTask completeTask(String taskId, int processed, int successCount, int failCount, String resultJson, String message) {
        AsyncTask task = requireTask(taskId);
        task.setStatus(AsyncTask.STATUS_SUCCESS);
        task.setProcessed(Math.max(0, processed));
        task.setSuccessCount(Math.max(0, successCount));
        task.setFailCount(Math.max(0, failCount));
        task.setResultJson(resultJson);
        task.setEndTime(new Date());
        baseMapper.updateById(task);
        pushProgress(task, "COMPLETED", message);
        return task;
    }

    /**
     * 标记任务失败（截断超长错误信息）并推送 FAILED 状态。
     */
    public AsyncTask failTask(String taskId, int processed, int successCount, int failCount, String errorMsg) {
        AsyncTask task = requireTask(taskId);
        String normalized = errorMsg == null ? "任务执行失败" : errorMsg.strip();
        if (normalized.length() > MAX_ERROR_LEN) {
            normalized = normalized.substring(0, MAX_ERROR_LEN);
        }
        task.setStatus(AsyncTask.STATUS_FAILED);
        task.setProcessed(Math.max(0, processed));
        task.setSuccessCount(Math.max(0, successCount));
        task.setFailCount(Math.max(0, failCount));
        task.setErrorMsg(normalized);
        task.setEndTime(new Date());
        baseMapper.updateById(task);
        pushProgress(task, "FAILED", normalized);
        return task;
    }

    /**
     * 查询当前登录用户拥有的异步任务详情。
     */
    public AsyncTask getOwnedTask(String taskId) {
        String userId = requireUserId();
        AsyncTask task = taskId == null || taskId.isBlank() ? null : baseMapper.selectById(taskId);
        if (task == null || !Objects.equals(userId, task.getCrtUser())) {
            throw new BuzzException("任务不存在或无权查看");
        }
        return task;
    }

    /**
     * 分页查询当前登录用户的异步任务列表。
     */
    public TableRet<AsyncTask> pageOwned(String bizType, String bizId, String status, int current, int pageSize) {
        String userId = requireUserId();
        if (current < 1 || pageSize < 1 || pageSize > 100) {
            throw new BuzzException("页码须大于零，每页最多 100 条");
        }
        LambdaQueryWrapper<AsyncTask> wrapper = new LambdaQueryWrapper<AsyncTask>()
                .eq(AsyncTask::getCrtUser, userId)
                .eq(bizType != null && !bizType.isBlank(), AsyncTask::getBizType, bizType == null ? null : bizType.strip())
                .eq(bizId != null && !bizId.isBlank(), AsyncTask::getBizId, bizId == null ? null : bizId.strip())
                .eq(status != null && !status.isBlank(), AsyncTask::getStatus, status == null ? null : status.strip())
                .orderByDesc(AsyncTask::getCrtTime);
        PageInfo<AsyncTask> pageInfo = PageHelper.startPage(current, pageSize)
                .doSelectPageInfo(() -> baseMapper.selectList(wrapper));
        return new TableRet<>(pageInfo);
    }

    private AsyncTask requireTask(String taskId) {
        AsyncTask task = taskId == null || taskId.isBlank() ? null : baseMapper.selectById(taskId);
        if (task == null) {
            throw new BuzzException("异步任务不存在：" + taskId);
        }
        return task;
    }

    private String requireUserId() {
        String userId = BaseContextHandler.getUserId();
        if (userId == null || userId.isBlank()) {
            throw new BuzzException("请先登录后再查询任务");
        }
        return userId;
    }

    private void pushProgress(AsyncTask task, String socketStatus, String message) {
        if (socketTaskProgressService == null) {
            return;
        }
        SocketTaskVo vo = new SocketTaskVo();
        vo.setTaskId(task.getId());
        vo.setName(task.getTaskName());
        vo.setTotal(task.getTotal() == null ? 0 : task.getTotal());
        vo.setCur(task.getProcessed() == null ? 0 : task.getProcessed());
        vo.setError(task.getFailCount() == null ? 0 : task.getFailCount());
        vo.setStatus(socketStatus);
        vo.setMessage(message);
        if (task.getBeginTime() != null) {
            vo.setStartTime(task.getBeginTime());
        }
        socketTaskProgressService.sendTaskProgress(vo);
    }
}
