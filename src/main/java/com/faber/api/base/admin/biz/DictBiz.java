package com.faber.api.base.admin.biz;

import com.faber.core.config.redis.annotation.FaCacheable;
import jakarta.annotation.Resource;

import com.faber.api.base.admin.entity.Dict;
import com.faber.api.base.admin.entity.DictData;
import com.faber.api.base.admin.enums.DictTypeEnum;
import com.faber.api.base.admin.mapper.DictMapper;
import com.faber.core.exception.BuzzException;
import com.faber.core.service.DictService;
import com.faber.core.utils.FaEnumUtils;
import com.faber.core.vo.utils.DictOption;
import com.faber.core.web.biz.BaseTreeBiz;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.util.*;

/**
 * 字典
 */
@Service
public class DictBiz extends BaseTreeBiz<DictMapper, Dict> implements DictService {

    @Resource DictDataBiz dictDataBiz;

    @Override
    public boolean save(Dict entity) {
        // 插入时校验编码是否重复
        long count = lambdaQuery().eq(Dict::getCode, entity.getCode()).count();
        if (count > 0) throw new BuzzException("字典分组编码重复");

        return super.save(entity);
    }

    @Override
    public boolean updateById(Dict entity) {
        if (entity.getParentId() == entity.getId().intValue()) {
            throw new BuzzException("父节点不能是自身");
        }

        // 插入时校验编码是否重复
        long count = lambdaQuery()
                .eq(Dict::getCode, entity.getCode())
                .ne(Dict::getId, entity.getId())
                .count();
        if (count > 0) throw new BuzzException("字典分组编码重复");

        return super.updateById(entity);
    }

    @Override
    public boolean removeById(Serializable id) {
        List<Dict> list = super.getAllChildrenFromNode(id);
        for (Dict o : list) {
            // 1. 逻辑删除字典类型
            super.removeById(o.getId());
        }
        return true;
    }

    @FaCacheable(name = "dict", key = "'code:' + #code", condition = "#code != null", tenant = false, expire = 300)
    public Dict getByCode(String code) {
        return lambdaQuery().eq(Dict::getCode, code).one();
    }

    public String getStrByCode(String code) {
        return getStrByCode(code, null);
    }

    public String getStrByCode(String code, String defaultValue) {
        Dict dict = getByCode(code);
        if (dict == null) {
            return defaultValue;
        }
        return dict.getValue();
    }

    @Override
    @FaCacheable(name = "dict", key = "'options:' + #code", condition = "#code != null", tenant = false, expire = 300)
    public List<DictOption<Serializable>> getOptionsByCode(String code) {
        Dict dict = getByCode(code);
        if (dict == null) return List.of();

        if (dict.getType() == DictTypeEnum.LINK_OPTIONS || dict.getType() == DictTypeEnum.LINK_TREE) {
            return dictDataBiz.getOptionsByDictId(dict.getId());
        }

        if (dict.getOptions() == null || dict.getOptions().length == 0) {
            return List.of();
        }
        List<DictOption<Serializable>> dictOptions = new ArrayList<>();
        for (int i = 0; i < dict.getOptions().length; i++) {
            Dict.Option option = dict.getOptions()[i];
            DictOption<Serializable> o = new DictOption<>();
            o.setLabel(option.getLabel());
            o.setValue(option.getValue());
            o.setSort(i + 1);
            dictOptions.add(o);
        }
        return dictOptions;
    }

    public <T extends Serializable> List<DictOption<T>> listEnum(String enumName) {
        return FaEnumUtils.toOptions(FaEnumUtils.<T>findEnumClass(enumName));
    }

}
