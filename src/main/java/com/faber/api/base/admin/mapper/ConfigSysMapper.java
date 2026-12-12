package com.faber.api.base.admin.mapper;

import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.admin.entity.ConfigSys;

/**
 * BASE-配置-系统配置
 * @author xu.pengfei
 * @email faberxu@gmail.com
 * @date 2022/12/12 10:10
 */
@FaCacheSource(name = "system:public", tenant = false, allEntries = true)
public interface ConfigSysMapper extends FaBaseMapper<ConfigSys> {

}
