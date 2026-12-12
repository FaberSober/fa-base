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
@FaCacheSource(name = RbacMenuMapper.PERMISSION_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface RbacMenuMapper extends FaBaseMapper<RbacMenu> {
    // 导航与接口权限共享失效范围，保留已有导航缓存名称。
    String PERMISSION_CACHE = "menu:navigation";
}
