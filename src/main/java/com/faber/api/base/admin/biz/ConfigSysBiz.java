package com.faber.api.base.admin.biz;

import com.faber.core.config.redis.annotation.FaCacheable;
import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.faber.api.base.admin.entity.ConfigSys;
import com.faber.api.base.admin.mapper.ConfigSysMapper;
import com.faber.api.base.admin.vo.ret.SystemConfigPo;
import com.faber.core.constant.FaSetting;
import com.faber.core.service.StorageService;
import com.faber.core.utils.FaFileUploadUtils;
import com.faber.core.vo.config.FaConfig;
import com.faber.core.web.biz.BaseBiz;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

/**
 * BASE-配置-系统配置
 * @author xu.pengfei
 * @email faberxu@gmail.com
 * @date 2022/12/12 10:11
 */
@Service
public class ConfigSysBiz extends BaseBiz<ConfigSysMapper, ConfigSys> {

    @Resource
    private FaSetting faSetting;

    @Lazy
    @Autowired
    private StorageService storageService;

    ConfigSys configSysCache;

    @Override
    public boolean updateById(ConfigSys entity) {
        if (!super.updateById(entity)) {
            return false;
        }

        this.refreshConfigSysCache();
        FaFileUploadUtils.clearQiniuUploadTokenCache();
        storageService.syncStorageDatabaseConfig();

        return true;
    }

    public ConfigSys getOne() {
        ConfigSys configSys = lambdaQuery().orderByDesc(ConfigSys::getId)
                .page(new Page<>(1, 1)).getRecords().stream().findFirst().orElse(null);
        if (configSys == null) {
            configSys = new ConfigSys();

            FaConfig config = new FaConfig();
            configSys.setData(config);

            save(configSys);
        }
        return configSys;
    }

    public FaConfig getConfig() {
        if (configSysCache == null) {
            configSysCache = this.getOne();
        }
        return configSysCache.getData();
    }

    public void refreshConfigSysCache() {
        configSysCache = this.getOne();
    }

    /**
     * 获取系统参数配置
     * @return
     */
    @FaCacheable(name = "system:public", key = "'settings'", tenant = false, expire = 300)
    public SystemConfigPo getSystemConfig() {
        ConfigSys configSys = getOne();

        SystemConfigPo po = new SystemConfigPo();
        // 系统服务配置
        BeanUtil.copyProperties(configSys.getData(), po);

        // 配置文件中的配置
        po.setPhpRedisAdmin(faSetting.getUrl().getPhpRedisAdmin());
        po.setSocketUrl(faSetting.getUrl().getSocketUrl());
        po.setKkFileViewUrl(faSetting.getUrl().getKkFileView());
        po.setOffline(faSetting.getConfig().getOffline());
        po.setTenantEnabled(faSetting.isTenantEnabled());

        return po;
    }
}
