package com.faber.api.base.tn.mapper;

import com.faber.api.base.rbac.mapper.RbacMenuMapper;
import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.api.base.tn.entity.TenantPermission;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import org.apache.ibatis.annotations.Param;

@FaCacheSource(name = RbacMenuMapper.PERMISSION_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface TenantPermissionMapper extends FaBaseMapper<TenantPermission> {

    TenantPermission selectByTenantIdAndMenuIdIgnoreLogic(
            @Param("tenantId") String tenantId,
            @Param("menuId") Long menuId
    );
}
