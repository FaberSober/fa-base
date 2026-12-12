package com.faber.api.base.admin.mapper;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.admin.entity.User;
import com.faber.core.config.redis.annotation.FaCacheIgnore;
import com.faber.core.config.redis.annotation.FaCacheSource;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

@FaCacheSource(name = UserMapper.AUTH_CACHE, tenant = false, coordinated = true)
public interface UserMapper extends FaBaseMapper<User> {
    String AUTH_CACHE = "auth:user:v2";

    @FaCacheIgnore
    int touchLastOnline(@Param("id") String id, @Param("now") Date now, @Param("cutoff") Date cutoff);

    List<User> listJoin(@Param("ew") QueryWrapper<User> wrapper);

}
