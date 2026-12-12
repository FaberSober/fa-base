package com.faber.api.base.admin.mapper;

import com.faber.core.config.mybatis.base.FaBaseMapper;
import com.faber.api.base.admin.entity.UserDevice;
import com.faber.api.portal.auth.vo.PortalLoginDeviceRetVo;
import com.faber.core.config.redis.annotation.FaCacheIgnore;
import com.faber.core.config.redis.annotation.FaCacheSource;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * BASE-用户设备
 * 
 * @author xu.pengfei
 * @email faberxu@gmail.com
 * @date 2024-01-11 14:52:44
 */
@FaCacheSource(name = UserDeviceMapper.AUTH_CACHE, tenant = false, allEntries = true, coordinated = true)
public interface UserDeviceMapper extends FaBaseMapper<UserDevice> {

    String AUTH_CACHE = "auth:device:v1";

    @FaCacheIgnore
    int touchLastOnline(@Param("id") int id, @Param("now") Date now, @Param("cutoff") Date cutoff);

    List<PortalLoginDeviceRetVo> selectPortalLoginDevices(
            @Param("userId") String userId,
            @Param("clientType") String clientType,
            @Param("currentDeviceId") String currentDeviceId
    );

}
