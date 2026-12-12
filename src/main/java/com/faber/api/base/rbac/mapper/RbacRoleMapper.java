package com.faber.api.base.rbac.mapper;

import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.rbac.entity.RbacRole;

/**
 * BASE-角色表
 * 
 * @author Farando
 * @email faberxu@gmail.com
 * @date 2022-09-19 11:40:40
 */
@FaCacheSource(name = RbacMenuMapper.PERMISSION_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface RbacRoleMapper extends FaBaseMapper<RbacRole> {
	
}
