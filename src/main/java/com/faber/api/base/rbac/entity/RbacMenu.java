package com.faber.api.base.rbac.entity;

import com.faber.api.base.icon.FaIcon;
import com.baomidou.mybatisplus.annotation.TableField;
import com.faber.core.config.mybatis.handler.UniversalJsonTypeHandler;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.alibaba.excel.annotation.ExcelIgnore;
import com.alibaba.excel.annotation.ExcelProperty;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.core.annotation.*;
import com.faber.core.bean.BaseDelEntity;
import com.faber.api.base.rbac.enums.RbacLinkTypeEnum;
import com.faber.api.base.rbac.enums.RbacMenuLevelEnum;
import com.faber.core.config.validator.validator.Vg;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;


/**
 * BASE-权限表
 * 
 * @author Farando
 * @email faberxu@gmail.com
 * @date 2022-09-19 11:40:40
 */
@FaModalName(name = "BASE-权限表")
@TableName(value = "base_rbac_menu", autoResultMap = true)
@Data
public class RbacMenu extends BaseDelEntity {

    @Null(groups = Vg.Crud.C.class)
    @NotNull(groups = Vg.Crud.U.class)
    @SqlTreeId
    @ExcelProperty("ID")
    @TableId(type = IdType.AUTO)
    private Long id;

    @ExcelIgnore
    @Size(max = 64)
    private String configKey;

    @NotNull
    @SqlTreeParentId
    @SqlEquals
    @ExcelProperty("父级ID")
    private Long parentId;

    @NotNull
    @SqlTreeName
    @ExcelProperty("名称")
    private String name;

    @SqlSorter
    @ExcelProperty("排序")
    private Integer sort;

    @ExcelProperty("模块：1-web/2-app")
    private RbacMenuScopeEnum scope;

    @ExcelProperty("租户必选权限")
    private Boolean tenantRequired;

    @NotNull
    @ExcelProperty("菜单等级：0-模块/1-菜单/9-按钮")
    private RbacMenuLevelEnum level;

    @ExcelProperty("图标标识")
    private String icon;

    @ExcelIgnore
    @TableField(typeHandler = UniversalJsonTypeHandler.class)
    private FaIcon iconConfig;

    @ExcelIgnore
    @JsonIgnore
    @TableField(exist = false)
    private boolean iconConfigProvided;

    @JsonSetter("iconConfig")
    public void setIconConfigFromJson(FaIcon value) {
        iconConfig = value;
        iconConfigProvided = true;
    }

    @ExcelProperty("是否启用0-禁用/1-启用")
    private Boolean status;

    @ExcelProperty("链接类型【1-内部链接(默认)2-外部链接】")
    private RbacLinkTypeEnum linkType;

    @ExcelProperty("链接地址【pathinfo#method】")
    private String linkUrl;

}
