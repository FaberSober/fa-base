package com.faber.api.base.telemetry.rest;

import com.faber.api.base.rbac.biz.RbacUserRoleBiz;
import com.faber.api.base.telemetry.service.ApiActivityAggregateService;
import com.faber.api.base.telemetry.service.ApiActivityQueryService;
import com.faber.core.annotation.FaNoLog;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.auth.UserNoPermissionException;
import com.faber.core.utils.BaseResHandler;
import com.faber.core.vo.msg.Ret;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/base/telemetry/apiActivity")
@RequiredArgsConstructor
public class ApiActivityController extends BaseResHandler {
    private final FaSetting settings;
    private final RbacUserRoleBiz roles;
    private final ApiActivityAggregateService aggregate;
    private final ApiActivityQueryService query;

    public record Range(LocalDate start, LocalDate end) {
        void validate(int maxYears) {
            if (start == null || end == null || end.isAfter(LocalDate.now()) || start.isAfter(end)
                    || start.isBefore(end.minusYears(maxYears).plusDays(1))) {
                throw new BuzzException("请选择不超过 " + maxYears + " 年的有效日期范围");
            }
        }
    }

    private String currentUser() {
        String id = BaseContextHandler.getUserId();
        if (id == null || id.isBlank()) throw new UserNoPermissionException("请先登录");
        return id;
    }

    private void require(String id, String permission) {
        if (!TenantContext.isSuperAdmin(id) && !roles.checkUserLinkUrl(id, permission))
            throw new UserNoPermissionException("无权访问 API 使用统计");
    }

    @FaNoLog
    @GetMapping("/daily")
    public Ret<ApiActivityQueryService.Report> daily(@RequestParam LocalDate start, @RequestParam LocalDate end,
            @RequestParam(defaultValue = "false") boolean all, @RequestParam(required = false) String userId,
            @RequestParam(defaultValue = "false") boolean ranking) {
        String id = currentUser();
        new Range(start, end).validate(2);
        if (all || ranking) require(id, "/admin/system/telemetry/apiActivity");
        return ok(query.report(start, end, all ? userId : id, ranking));
    }

    @PostMapping("/rebuild")
    public Ret<Integer> rebuild(@RequestBody Range range) {
        String id = currentUser();
        require(id, "/admin/system/telemetry/apiActivity");
        require(id, "/api/base/telemetry/apiActivity/rebuild#POST");
        range.validate(1);
        return ok(aggregate.rebuildForCaller(range.start(), range.end(), settings.isTenantEnabled()));
    }
}
