package com.faber.api.base.tn.mapper;

import com.faber.api.base.tn.entity.TenantUser;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.core.config.redis.annotation.FaCacheSource;
import org.apache.ibatis.annotations.Param;

@FaCacheSource(name = TenantMapper.AUTH_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface TenantUserMapper extends FaBaseMapper<TenantUser> {

    TenantUser selectByTenantIdAndUserIdIgnoreLogic(
            @Param("tenantId") String tenantId,
            @Param("userId") String userId
    );
}
