package com.faber.config.filter;

import cn.hutool.crypto.SecureUtil;
import com.faber.api.base.admin.biz.ConfigSysBiz;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.config.interceptor.RequestMetadataInterceptor;
import com.faber.core.annotation.FaNoLog;
import com.faber.core.annotation.LogNoRet;
import com.faber.core.constant.CommonConstants;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.vo.config.FaConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RequestPipelineTest {
    private int limit = 16384;
    private final FaConfig config = new FaConfig();
    private final RequestLogWriter logs = mock(RequestLogWriter.class);

    private MockMvc mvc(boolean intact) {
        FaSetting settings = new FaSetting();
        settings.setSafety(new FaSetting.Safety());
        settings.getSafety().setIntact(intact);
        settings.getSafety().setSecret("test");
        RequestAgainFilter log = new RequestAgainFilter();
        log.configSysBiz = mock(ConfigSysBiz.class);
        when(log.configSysBiz.getConfig()).thenReturn(config);
        log.requestLogWriter = logs;
        log.bodyLimit = limit;
        return MockMvcBuilders.standaloneSetup(new Endpoints())
                .addFilters(new RequestContextFilter(), new RequestIntegrityFilter(settings), log)
                .addInterceptors(new RequestMetadataInterceptor()).build();
    }

    @RestController
    static class Endpoints {
        @PostMapping(value = {"/api/echo/{id}", "/api/base/admin/auth/login", "/api/base/admin/logApi/page"}, produces = "application/json;charset=UTF-8")
        String echo(@RequestBody String body) { return body; }

        @PostMapping("/api/audit")
        String audit() {
            BaseContextHandler.setLogin(true);
            BaseContextHandler.setUserId("u1");
            BaseContextHandler.setName("测试用户");
            BaseContextHandler.setLogRemark("测试备注");
            return "ok";
        }

        @FaNoLog
        @PostMapping("/api/ignore")
        String ignore() { return "ok"; }

        @LogNoRet
        @PostMapping("/api/hidden")
        String hidden() { return "{\"value\":1}"; }
    }

    @Test
    void snapshotsAuditFieldsBeforeContextCleanup() throws Exception {
        long start = System.currentTimeMillis();
        mvc(false).perform(post("/api/audit").header("X-Forwarded-For", "192.0.2.1"))
                .andExpect(content().string("ok"));
        var saved = ArgumentCaptor.forClass(LogApi.class);
        verify(logs).submit(saved.capture());
        LogApi entry = saved.getValue();
        assertEquals("u1", entry.getCrtUser());
        assertEquals("测试用户", entry.getCrtName());
        assertEquals("测试备注", entry.getRemark());
        assertEquals("192.0.2.1", entry.getCrtHost());
        assertTrue(entry.getCrtTime().getTime() >= start && entry.getCrtTime().getTime() <= System.currentTimeMillis());
        assertNull(BaseContextHandler.getHoldMap());
    }

    @Test
    void signaturesDoNotDependOnLogging() throws Exception {
        MockMvc mvc = mvc(true);
        String path = "/api/echo/1";
        String body = "{\"id\":1}";
        for (String level : new String[]{"no", "simple", "all"}) {
            config.setLogSaveLevel(level);
            var signed = post(path).header(CommonConstants.FA_FROM, "web").header("timestamp", "10")
                    .header("us", SecureUtil.md5(path + "@@10@@test")).contentType("application/json").content(body);
            assertThrows(BuzzException.class, () -> mvc.perform(signed));
            signed.header("bs", SecureUtil.md5(body + "@@10@@test"));
            mvc.perform(signed).andExpect(status().isOk()).andExpect(content().string(body));
        }
        var saved = ArgumentCaptor.forClass(LogApi.class);
        verify(logs, times(2)).submit(saved.capture());
        assertEquals("", saved.getAllValues().get(0).getRequest());
        assertEquals(body, saved.getValue().getRequest());
    }

    @Test
    void protectsLogFieldsWithoutChangingResponse() throws Exception {
        MockMvc mvc = mvc(false);
        String body = "{\"rows\":[{\"access_token\":\"private\",\"password\":\"private\",\"id\":1}]}";
        mvc.perform(post("/api/echo/private?key=private").header("Authorization", "private").contentType("application/json").content(body))
                .andExpect(content().string(body));
        mvc.perform(post("/api/base/admin/auth/login").contentType("application/json").content(body)).andExpect(content().string(body));
        mvc.perform(post("/api/hidden")).andExpect(header().doesNotExist("LogNoRet"));
        mvc.perform(post("/api/ignore")).andExpect(header().doesNotExist("FaNoLog"));
        mvc.perform(post("/api/base/admin/logApi/page").contentType("application/json").content(body)).andExpect(content().string(body));
        var saved = ArgumentCaptor.forClass(LogApi.class);
        verify(logs, times(3)).submit(saved.capture());
        LogApi echo = saved.getAllValues().get(0);
        assertEquals("/api/echo/{id}", echo.getUrl());
        assertFalse(echo.getHeaders().contains("private"));
        assertEquals(body.replace("private", "***"), echo.getRequest());
        assertEquals(echo.getRequest(), echo.getResponse());
        assertEquals("", saved.getAllValues().get(1).getRequest());
        assertEquals("", saved.getAllValues().get(1).getResponse());
        assertEquals("", saved.getValue().getResponse());
        assertEquals("", ApiLogPrivacy.json("{invalid"));
    }

    @Test
    void limitsBothBodiesByBytesWithoutLoggingPartialJson() throws Exception {
        String body = "{\"id\":\"中文\"}";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        limit = bytes.length - 1;
        mvc(false).perform(post("/api/echo/1").contentType("application/json;charset=UTF-8").content(bytes))
                .andExpect(content().bytes(bytes));
        var saved = ArgumentCaptor.forClass(LogApi.class);
        verify(logs).submit(saved.capture());
        LogApi entry = saved.getValue();
        assertEquals(limit + 1, entry.getReqSize());
        assertEquals(limit + 1, entry.getRetSize());
        assertEquals("[正文超限，已截断]", entry.getRequest());
        assertEquals(entry.getRequest(), entry.getResponse());
    }

    @Test
    void jsonWithoutCharsetUsesUtf8ForBothLogAndWire() throws Exception {
        String body = "{\"id\":\"中文\"}";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        limit = bytes.length;
        mvc(false).perform(post("/api/echo/1").contentType("application/json").content(bytes))
                .andExpect(content().bytes(bytes));
        var saved = ArgumentCaptor.forClass(LogApi.class);
        verify(logs).submit(saved.capture());
        assertEquals(body, saved.getValue().getRequest());
        assertEquals(body, saved.getValue().getResponse());
    }

    @Test
    void cleanupRunsEvenWhenDispatchFails() {
        for (String path : new String[]{"/api/example", "/outapi/example"}) {
            var request = new MockHttpServletRequest("GET", path);
            assertThrows(IOException.class, () -> new RequestContextFilter().doFilter(request,
                    new MockHttpServletResponse(), (req, res) -> {
                        BaseContextHandler.useAdmin();
                        TenantContext.setTenantId("tenant");
                        throw new IOException("test");
                    }));
            assertNull(BaseContextHandler.getUserId());
            assertNull(TenantContext.getTenantId());
        }
    }
}
