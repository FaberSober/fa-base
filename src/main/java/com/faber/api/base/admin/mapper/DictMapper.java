package com.faber.api.base.admin.mapper;

import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.admin.entity.Dict;

/**
 * 字典
 */
@FaCacheSource(name = "dict", tenant = false, allEntries = true)
public interface DictMapper extends FaBaseMapper<Dict> {
	
}
