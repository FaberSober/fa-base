package com.faber.api.base.tn.mapper;

import com.faber.api.base.tn.entity.Tenant;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.core.config.redis.annotation.FaCacheSource;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

@FaCacheSource(name = TenantMapper.AUTH_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface TenantMapper extends FaBaseMapper<Tenant> {

    String AUTH_CACHE = "auth:tenants:v1";

    record Access(String id, Date expireTime) {}

    List<Access> selectAccess(@Param("userId") String userId, @Param("superAdmin") boolean superAdmin);

    Tenant selectByCodeIgnoreLogic(@Param("code") String code);
}
