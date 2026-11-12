package com.faber.api.base.admin.biz;

import com.faber.api.base.rbac.biz.RbacRoleMenuBiz;
import com.faber.api.base.tn.biz.TenantBiz;
import com.faber.api.base.tn.entity.Tenant;
import com.faber.core.constant.FaSetting;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.*;

class SystemBootstrapBizTest {

    @Test
    void shouldOnlyInitializeBaseDataWhenTenantModeIsDisabled() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        TenantBiz tenantBiz = mock(TenantBiz.class);
        RbacRoleMenuBiz roleMenuBiz = mock(RbacRoleMenuBiz.class);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq("admin_role_menu")))
                .thenReturn(false);
        when(jdbcTemplate.update(anyString(), eq(true), eq("admin_role_menu"))).thenReturn(1);

        SystemBootstrapBiz biz = createBiz(false, jdbcTemplate, tenantBiz, roleMenuBiz);
        biz.initializeAfterDbScripts();

        verify(tenantBiz).ensureDefaultTenant();
        verify(tenantBiz, never()).initializeDefaultTenantAccess(any());
        verify(roleMenuBiz).initAdminRoleMenu();
        verify(jdbcTemplate, never()).queryForObject(anyString(), eq(Boolean.class), eq("default_tenant_access"));
    }

    @Test
    void shouldInitializeTenantAccessWhenTenantModeIsEnabled() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        TenantBiz tenantBiz = mock(TenantBiz.class);
        RbacRoleMenuBiz roleMenuBiz = mock(RbacRoleMenuBiz.class);
        Tenant tenant = new Tenant();
        when(tenantBiz.ensureDefaultTenant()).thenReturn(tenant);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq("admin_role_menu")))
                .thenReturn(true);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq("default_tenant_access")))
                .thenReturn(false);
        when(jdbcTemplate.update(anyString(), eq(true), eq("default_tenant_access"))).thenReturn(1);

        createBiz(true, jdbcTemplate, tenantBiz, roleMenuBiz).initializeAfterDbScripts();

        verify(tenantBiz).initializeDefaultTenantAccess(tenant);
        verify(roleMenuBiz, never()).initAdminRoleMenu();
        verify(jdbcTemplate).update(anyString(), eq(true), eq("default_tenant_access"));
    }

    private SystemBootstrapBiz createBiz(boolean tenantEnabled, JdbcTemplate jdbcTemplate,
                                        TenantBiz tenantBiz, RbacRoleMenuBiz roleMenuBiz) {
        FaSetting setting = new FaSetting();
        FaSetting.Tenant tenant = new FaSetting.Tenant();
        tenant.setEnabled(tenantEnabled);
        setting.setTenant(tenant);
        SystemBootstrapBiz biz = new SystemBootstrapBiz();
        ReflectionTestUtils.setField(biz, "faSetting", setting);
        ReflectionTestUtils.setField(biz, "jdbcTemplate", jdbcTemplate);
        ReflectionTestUtils.setField(biz, "tenantBiz", tenantBiz);
        ReflectionTestUtils.setField(biz, "rbacRoleMenuBiz", roleMenuBiz);
        return biz;
    }
}
