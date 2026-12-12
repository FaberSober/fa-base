package com.faber.api.base.rbac.mapper;

import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.rbac.entity.RbacMenu;

/**
 * BASE-权限表
 * 
 * @author Farando
 * @email faberxu@gmail.com
 * @date 2022-09-19 11:40:40
 */
@FaCacheSource(name = "menu:navigation", tenant = false, allEntries = true)
public interface RbacMenuMapper extends FaBaseMapper<RbacMenu> {
	
}
