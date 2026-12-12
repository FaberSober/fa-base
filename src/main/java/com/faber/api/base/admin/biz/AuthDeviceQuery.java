package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.faber.api.base.admin.entity.UserDevice;
import com.faber.api.base.admin.mapper.UserDeviceMapper;
import com.faber.api.base.telemetry.enums.TelemetryClientTypeEnum;
import com.faber.core.config.redis.annotation.FaCacheable;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.auth.UserTokenException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthDeviceQuery {
    private final UserDeviceMapper mapper;

    public record Device(Integer id, Boolean enabled, boolean revoked) {}

    @FaCacheable(name = UserDeviceMapper.AUTH_CACHE, key = "'legacy:' + #deviceId",
            tenant = false, expire = 300, coordinated = true)
    public Device legacy(String deviceId) {
        var matches = mapper.selectList(Wrappers.<UserDevice>lambdaQuery()
                .select(UserDevice::getId, UserDevice::getEnable)
                .eq(UserDevice::getDeviceId, deviceId)
                .isNull(UserDevice::getClientType));
        if (matches.size() > 1) throw new BuzzException("重复设备编码，请联系管理员");
        if (matches.isEmpty()) return null;
        UserDevice device = matches.get(0);
        return new Device(device.getId(), device.getEnable(), false);
    }

    @FaCacheable(name = UserDeviceMapper.AUTH_CACHE, key = "'mobile:' + #userId.length() + ':' + #userId + ':' + #deviceId",
            tenant = false, expire = 300, coordinated = true)
    public Device mobile(String userId, String deviceId) {
        var matches = mapper.selectList(Wrappers.<UserDevice>lambdaQuery()
                .select(UserDevice::getId, UserDevice::getTrustRevokedAt)
                .eq(UserDevice::getUserId, userId)
                .eq(UserDevice::getClientType, TelemetryClientTypeEnum.MOBILE.getValue())
                .eq(UserDevice::getDeviceId, deviceId));
        if (matches.size() > 1) throw new UserTokenException("设备登记异常，请重新登录");
        if (matches.isEmpty()) return null;
        UserDevice device = matches.get(0);
        return new Device(device.getId(), null, device.getTrustRevokedAt() != null);
    }
}
