package com.faber.api.base.rbac.biz;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.faber.api.base.rbac.entity.RbacMenu;
import com.faber.api.base.rbac.enums.RbacLinkTypeEnum;
import com.faber.api.base.rbac.enums.RbacMenuLevelEnum;
import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.api.base.rbac.mapper.RbacMenuMapper;
import com.faber.api.base.rbac.vo.query.RbacMenuImportReqVo;
import com.faber.api.base.rbac.vo.ret.RbacMenuExportVo;
import com.faber.core.exception.BuzzException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RbacMenuSvgTest {
    private static final String OPEN_SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\">";
    private static final String COLOR_SVG = OPEN_SVG
            + "<defs><linearGradient id=\"brand\"><stop stop-color=\"#f00\"/><stop offset=\"1\" stop-color=\"#00f\"/>"
            + "</linearGradient></defs><path d=\"M0 0h10v10Z\" fill=\"url(#brand)\" style=\"stroke: rgb(0, 255, 0)\"/></svg>";

    @Test
    void retainsNativeColorsAndLocalGradients() {
        assertEquals(COLOR_SVG, RbacMenuSvg.validate(COLOR_SVG, RbacMenuScopeEnum.WEB));
        assertThrows(BuzzException.class, () -> RbacMenuSvg.validate(COLOR_SVG, RbacMenuScopeEnum.APP));
    }

    @Test
    void enforcesTheLimitInUtf8Bytes() {
        String start = OPEN_SVG + "<title>";
        String end = "</title></svg>";
        String atLimit = start + "界".repeat(5000) + "a".repeat(16_384 - 15_000 - start.length() - end.length()) + end;
        assertEquals(atLimit, RbacMenuSvg.validate(atLimit, RbacMenuScopeEnum.WEB));
        assertThrows(BuzzException.class, () -> RbacMenuSvg.validate(atLimit + " ", RbacMenuScopeEnum.WEB));
    }

    @Test
    void rejectsUnsupportedSvgContent() {
        for (String svg : List.of(
                OPEN_SVG + "<script/></svg>",
                OPEN_SVG + "<path onload=\"x\"/></svg>",
                OPEN_SVG + "<path style=\"fill: url(https://example.invalid/paint.svg)\"/></svg>",
                "<?xml-stylesheet href=\"https://example.invalid/icon.css\"?>" + COLOR_SVG,
                "<!DOCTYPE svg>" + COLOR_SVG)) {
            assertThrows(BuzzException.class, () -> RbacMenuSvg.validate(svg, RbacMenuScopeEnum.WEB));
        }
    }

    @Test
    void jsonRoundTripUpdatesAnExistingMenuWithTheSvg() throws Exception {
        RbacMenu current = menu();
        current.setIcon("mdi:home");
        RbacMenu source = menu();
        source.setIconSvg(COLOR_SVG);
        RbacMenuMapper mapper = mock(RbacMenuMapper.class);
        RbacMenuBiz biz = importBiz(current, mapper);
        RbacMenuImportReqVo request = request(RbacMenuExportVo.Node.from(source, null));

        assertEquals(1, biz.previewImport(request).getUpdateCount());
        assertEquals(1, biz.commitImport(request).getUpdatedCount());
        ArgumentCaptor<RbacMenu> saved = ArgumentCaptor.forClass(RbacMenu.class);
        verify(mapper).updateById(saved.capture());
        assertEquals(COLOR_SVG, saved.getValue().getIconSvg());
        assertEquals("", saved.getValue().getIcon());
    }

    @Test
    void oldJsonWithABuiltInIconClearsAnExistingSvg() throws Exception {
        RbacMenu current = menu();
        current.setIconSvg(COLOR_SVG);
        RbacMenu source = menu();
        source.setIcon("mdi:home");
        RbacMenuMapper mapper = mock(RbacMenuMapper.class);
        RbacMenuBiz biz = importBiz(current, mapper);
        RbacMenuImportReqVo request = request(RbacMenuExportVo.Node.from(source, null));

        assertEquals(1, biz.previewImport(request).getUpdateCount());
        biz.commitImport(request);
        ArgumentCaptor<RbacMenu> saved = ArgumentCaptor.forClass(RbacMenu.class);
        verify(mapper).updateById(saved.capture());
        assertEquals("", saved.getValue().getIconSvg());
        assertEquals("mdi:home", saved.getValue().getIcon());
    }

    private static RbacMenu menu() {
        RbacMenu menu = new RbacMenu();
        menu.setId(1L);
        menu.setConfigKey("test-menu");
        menu.setParentId(0L);
        menu.setName("测试模块");
        menu.setSort(1);
        menu.setScope(RbacMenuScopeEnum.WEB);
        menu.setLevel(RbacMenuLevelEnum.APP);
        menu.setStatus(true);
        menu.setTenantRequired(false);
        menu.setLinkType(RbacLinkTypeEnum.INNER);
        menu.setLinkUrl("/admin/home");
        return menu;
    }

    private static RbacMenuBiz importBiz(RbacMenu current, RbacMenuMapper mapper) {
        when(mapper.selectList(any())).thenReturn(List.of(current));
        when(mapper.updateById(any(RbacMenu.class))).thenReturn(1);
        RbacMenuBiz biz = new RbacMenuBiz() {
            @Override
            public LambdaQueryChainWrapper<RbacMenu> lambdaQuery() {
                return new LambdaQueryChainWrapper<>(mapper, RbacMenu.class);
            }
        };
        ReflectionTestUtils.setField(biz, "baseMapper", mapper);
        return biz;
    }

    private static RbacMenuImportReqVo request(RbacMenuExportVo.Node node) throws Exception {
        RbacMenuExportVo config = new RbacMenuExportVo();
        config.setSchema("fa-admin.menu");
        config.setVersion(1);
        config.setScope(RbacMenuScopeEnum.WEB);
        config.setNodes(List.of(node));
        ObjectMapper json = new ObjectMapper();
        RbacMenuImportReqVo request = new RbacMenuImportReqVo();
        request.setScope(RbacMenuScopeEnum.WEB);
        request.setConfig(json.readValue(json.writeValueAsString(config), RbacMenuExportVo.class));
        return request;
    }
}
