package com.faber.api.base.tn.biz;

import com.faber.api.base.tn.mapper.TenantMapper;
import com.faber.core.config.redis.annotation.FaCacheable;
import com.faber.core.context.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthTenantQuery {
    private final TenantMapper mapper;

    // 认证时尚未确定当前租户，按用户缓存有序关系，每次解析时检查到期时间。
    @FaCacheable(name = TenantMapper.AUTH_CACHE, key = "#userId", tenant = false, expire = 300, coordinated = true)
    public List<TenantMapper.Access> find(String userId) {
        return mapper.selectAccess(userId, TenantContext.isSuperAdmin(userId));
    }
}
