package com.faber.api.base.admin.mapper;

import com.faber.core.config.redis.annotation.FaCacheSource;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.admin.entity.DictData;

/**
 * BASE-字典值
 * 
 * @author xu.pengfei
 * @email 1508075252@qq.com
 * @date 2025-07-08 17:22:52
 */
@FaCacheSource(name = "dict", tenant = false, allEntries = true)
public interface DictDataMapper extends FaBaseMapper<DictData> {
	
}
