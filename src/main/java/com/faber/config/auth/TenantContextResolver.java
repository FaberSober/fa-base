package com.faber.config.auth;

import cn.hutool.core.util.StrUtil;
import com.faber.api.base.tn.biz.AuthTenantQuery;
import com.faber.core.constant.CommonConstants;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.auth.UserTokenException;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * 登录请求的租户上下文解析。
 */
@Component
public class TenantContextResolver {

    @Resource
    private AuthTenantQuery authTenantQuery;

    @Resource
    private FaSetting faSetting;

    public void resolve(HttpServletRequest request, String userId) {
        TenantContext.clear();
        if (!faSetting.isTenantEnabled()) {
            return;
        }

        if (StrUtil.isBlank(userId)) throw new UserTokenException("账户信息无效");
        String requested = request.getHeader(CommonConstants.FA_TN_TENANT_ID);
        boolean explicit = StrUtil.isNotBlank(requested);
        var access = authTenantQuery.find(userId);
        long now = System.currentTimeMillis();
        for (var tenant : access) {
            if (explicit && !requested.equals(tenant.id())) continue;
            if (tenant.expireTime() != null && tenant.expireTime().getTime() <= now) continue;
            TenantContext.setTenantId(tenant.id());
            return;
        }
        if (explicit) throw new UserTokenException("当前账户无权访问该租户");
        if (!TenantContext.isSuperAdmin(userId)) {
            throw new UserTokenException("当前账户未绑定可用租户");
        }
    }
}
