package com.faber.api.base.rbac.biz;

import com.faber.api.base.rbac.mapper.RbacMenuMapper;
import com.faber.api.base.rbac.mapper.RbacUserRoleMapper;
import com.faber.core.config.redis.annotation.FaCacheable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthPermissionQuery {
    private final RbacUserRoleMapper mapper;

    // 用长度区分含分隔符的标识，空租户仅用于不受租户限制的查询。
    @FaCacheable(name = RbacMenuMapper.PERMISSION_CACHE, tenant = false, expire = 300, coordinated = true,
            key = "'link:' + (#tenantId == null ? '-' : #tenantId.length() + ':' + #tenantId)"
                    + " + ':' + #userId.length() + ':' + #userId + ':' + #linkUrl")
    public boolean granted(String userId, String linkUrl, String tenantId) {
        return mapper.countByUserIdAndLinkUrl(userId, linkUrl, tenantId) > 0;
    }
}
