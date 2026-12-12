package com.faber.config.auth;

import com.faber.api.base.tn.biz.AuthTenantQuery;
import com.faber.api.base.tn.mapper.TenantMapper.Access;
import com.faber.core.constant.CommonConstants;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.auth.UserTokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantContextResolverTest {

    private final AuthTenantQuery authTenantQuery = mock(AuthTenantQuery.class);
    private final FaSetting faSetting = new FaSetting();
    private final TenantContextResolver resolver = new TenantContextResolver();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(resolver, "authTenantQuery", authTenantQuery);
        ReflectionTestUtils.setField(resolver, "faSetting", faSetting);
        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        BaseContextHandler.remove();
    }

    @Test
    void disabledTenantModeClearsContextAndIgnoresHeader() {
        enableTenant(false);
        TenantContext.setTenantId("stale-tenant");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("fa-tn-tenant-id", "request-tenant");

        resolver.resolve(request, "user-1");

        assertNull(TenantContext.getTenantId());
    }

    @Test
    void enabledTenantModeUsesRequestedTenant() {
        enableTenant(true);
        when(authTenantQuery.find("user-1")).thenReturn(List.of(new Access("tenant-2", null)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("fa-tn-tenant-id", "tenant-2");

        resolver.resolve(request, "user-1");

        assertEquals("tenant-2", TenantContext.getTenantId());
    }

    @Test
    void enabledTenantModeRejectsUserWithoutDefaultTenant() {
        enableTenant(true);
        when(authTenantQuery.find("user-1")).thenReturn(List.of());

        assertThrows(UserTokenException.class,
                () -> resolver.resolve(new MockHttpServletRequest(), "user-1"));
    }

    @Test
    void expiredMembershipCannotBeSelectedFromCachedList() {
        enableTenant(true);
        when(authTenantQuery.find("user-1")).thenReturn(List.of(
                new Access("expired", new Date(0)), new Access("valid", null)));
        var request = new MockHttpServletRequest();
        resolver.resolve(request, "user-1");
        assertEquals("valid", TenantContext.getTenantId());
        request.addHeader(CommonConstants.FA_TN_TENANT_ID, "expired");
        assertThrows(UserTokenException.class, () -> resolver.resolve(request, "user-1"));
        assertNull(TenantContext.getTenantId());
    }

    @Test
    void superAdminMayHaveNoDefaultButCannotSpecifyAnUnavailableTenant() {
        enableTenant(true);
        when(authTenantQuery.find(CommonConstants.SUPER_ADMIN_ID)).thenReturn(List.of());
        var request = new MockHttpServletRequest();
        resolver.resolve(request, CommonConstants.SUPER_ADMIN_ID);
        assertNull(TenantContext.getTenantId());
        request.addHeader(CommonConstants.FA_TN_TENANT_ID, "missing");
        assertThrows(UserTokenException.class, () -> resolver.resolve(request, CommonConstants.SUPER_ADMIN_ID));
    }

    private void enableTenant(boolean enabled) {
        FaSetting.Tenant tenant = new FaSetting.Tenant();
        tenant.setEnabled(enabled);
        faSetting.setTenant(tenant);
    }
}
