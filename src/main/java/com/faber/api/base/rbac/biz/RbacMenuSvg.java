package com.faber.api.base.rbac.biz;

import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.core.exception.BuzzException;
import com.faber.api.base.icon.IconSvg;

final class RbacMenuSvg {
    static String validate(String svg, RbacMenuScopeEnum scope) {
        String content = IconSvg.validate(svg);
        if (!content.isEmpty() && scope != RbacMenuScopeEnum.WEB) {
            throw new BuzzException("自定义 SVG 图标仅支持网页端菜单");
        }
        return content;
    }
}
