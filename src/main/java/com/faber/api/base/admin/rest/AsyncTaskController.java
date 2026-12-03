package com.faber.api.base.admin.rest;

import com.faber.api.base.admin.biz.AsyncTaskBiz;
import com.faber.api.base.admin.entity.AsyncTask;
import com.faber.core.annotation.FaLogBiz;
import com.faber.core.annotation.LogNoRet;
import com.faber.core.utils.BaseResHandler;
import com.faber.core.vo.msg.Ret;
import com.faber.core.vo.msg.TableRet;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * BASE-通用异步任务只读查询接口
 */
@FaLogBiz("通用异步任务")
@RestController
@RequestMapping("/api/base/admin/asyncTask")
@RequiredArgsConstructor
public class AsyncTaskController extends BaseResHandler {

    private final AsyncTaskBiz asyncTaskBiz;

    public record AsyncTaskQueryVo(String bizType, String bizId, String status, Integer current, Integer pageSize) {
    }

    @GetMapping("/getById/{id}")
    @LogNoRet
    public Ret<AsyncTask> getById(@PathVariable String id) {
        return ok(asyncTaskBiz.getOwnedTask(id));
    }

    @PostMapping("/page")
    @LogNoRet
    public TableRet<AsyncTask> page(@RequestBody(required = false) AsyncTaskQueryVo query) {
        String bizType = query == null ? null : query.bizType();
        String bizId = query == null ? null : query.bizId();
        String status = query == null ? null : query.status();
        int current = query == null || query.current() == null ? 1 : query.current();
        int pageSize = query == null || query.pageSize() == null ? 20 : query.pageSize();
        return asyncTaskBiz.pageOwned(bizType, bizId, status, current, pageSize);
    }
}
