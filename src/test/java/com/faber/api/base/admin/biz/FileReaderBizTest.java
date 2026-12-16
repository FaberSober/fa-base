package com.faber.api.base.admin.biz;

import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.redisson.api.*;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class FileReaderBizTest {
    final FileReaderProperties config = new FileReaderProperties();
    final FileSaveBiz files = mock(FileSaveBiz.class);
    final FaRedisUtils redis = mock(FaRedisUtils.class);
    final org.springframework.beans.factory.ObjectProvider<DiskPreviewAccess> access =
            mock(org.springframework.beans.factory.ObjectProvider.class);
    final FaSetting faSetting = mock(FaSetting.class);
    final FileReaderBiz biz = new FileReaderBiz(config, faSetting, new FileReaderClient(config), redis, files, access);
    final FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
    final FileSave file = new FileSave();
    final Map<String, String> values = new HashMap<>();
    final Map<String, String> active = new HashMap<>();
    final RBucket<String> gate = mock(RBucket.class);
    HttpServer server;
    volatile int status = 200;
    volatile int deleteStatus = 204;
    volatile String body, auth, deleted, app, tenant;
    volatile String response = "{\"id\":\"0123456789abcdef\",\"entry\":\"/view/0123456789abcdef\"}";

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/previews", exchange -> {
            try (exchange) {
                app = exchange.getRequestHeaders().getFirst("X-Viewer-App");
                tenant = exchange.getRequestHeaders().getFirst("X-Viewer-Tenant");
                auth = exchange.getRequestHeaders().getFirst("Authorization");
                if ("DELETE".equals(exchange.getRequestMethod())) {
                    deleted = exchange.getRequestURI().getPath();
                    exchange.sendResponseHeaders(deleteStatus, -1);
                    return;
                }
                body = new String(exchange.getRequestBody().readAllBytes());
                if (status == 0) return;
                if (status == -1) {
                    try {
                        Thread.sleep(1200);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return;
                }
                exchange.sendResponseHeaders(status, 0);
                exchange.getResponseBody().write(response.getBytes());
            }
        });
        server.createContext("/api/capabilities", exchange -> {
            try (exchange) {
                if (!"admin".equals(exchange.getRequestHeaders().getFirst("X-Viewer-App"))
                        || !("Bearer " + config.getAppKey()).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                var formats = Set.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx");
                var limits = new HashMap<String, Long>();
                formats.forEach(ext -> limits.put(ext, 8388608L));
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(JSON.toJSONBytes(Map.of("formats", formats, "maxBytes", limits)));
            }
        });
        server.start();
        config.setEndpoint("http://127.0.0.1:" + server.getAddress().getPort());
        config.setOrigin("https://files.example");
        config.setAppKey(java.util.UUID.randomUUID().toString());
        when(faSetting.isTenantEnabled()).thenReturn(true);
        config.setAppId("admin");
        grant.setFileId("f");
        grant.setTenantId("t");
        grant.setDownloadAllowed(true);
        grant.setUserId("u");
        grant.setWatermarkText("测试/u");
        file.setId("f");
        file.setCrtUser("u");
        file.setExt("pdf");
        file.setContentType("application/pdf");
        file.setOriginalFilename("附件.PDF");
        file.setSize(8388608L);
        when(files.getById("f")).thenReturn(file);
        var redisson = mock(RedissonClient.class);
        when(redis.getRedisson()).thenReturn(redisson);
        when(redis.buildKey(anyString())).thenAnswer(i -> i.getArgument(0));
        when(redisson.<String>getBucket(anyString())).thenReturn(gate);
        when(gate.setIfAbsent(eq("1"), any(Duration.class))).thenReturn(true);
        RMapCache<String,String> map = mock(RMapCache.class);
        when(redisson.<String,String>getMapCache(anyString())).thenReturn(map);
        when(map.get(anyString())).thenAnswer(i -> active.get(i.getArgument(0)));
        when(map.readAllMap()).thenAnswer(i -> Map.copyOf(active));
        when(map.replace(anyString(), anyString(), anyString()))
                .thenAnswer(i -> active.replace(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
        when(map.remove(anyString())).thenAnswer(i -> active.remove(i.getArgument(0)));
        when(map.put(anyString(), anyString(), anyLong(), any(TimeUnit.class)))
                .thenAnswer(i -> active.put(i.getArgument(0), i.getArgument(1)));
        when(redis.getStr(anyString())).thenAnswer(i -> values.get(i.getArgument(0)));
        doAnswer(i -> values.put(i.getArgument(0), i.getArgument(1))).when(redis)
                .set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    void managedReaderDiscoversFormatsAndRevokesWithinTenant() {
        server.removeContext("/api/capabilities");
        config.setAppKey(null);
        config.setAppId("tom");
        assertNull(offer());
        config.setAppKey(java.util.UUID.randomUUID().toString());
        server.createContext("/api/capabilities", exchange -> {
            try (exchange) {
                if (!"tom".equals(exchange.getRequestHeaders().getFirst("X-Viewer-App"))
                        || !("Bearer " + config.getAppKey()).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write("{\"formats\":[\"zip\"],\"maxBytes\":{\"zip\":512}}".getBytes());
            }
        });
        grant.setTenantId("branch");
        assertNull(offer());
        file.setExt("zip");
        file.setOriginalFilename("资料.zip");
        file.setContentType("application/zip");
        assertNull(offer());
        file.setSize(512L);
        var result = biz.open(offer(), false, false);
        assertEquals("tom", app);
        assertEquals("branch", tenant);
        assertEquals("branch", JSON.parseObject(body).getString("tenant"));
        assertEquals("tom", JSON.parseObject(body).getString("source"));
        tenant = null;
        assertTrue(biz.close(result.closeHandle()));
        assertEquals("branch", tenant);
    }

    @AfterEach
    void stop() {
        server.stop(0);
        BaseContextHandler.remove();
    }

    String offer() {
        values.put("file-preview:session:s", JSON.toJSONString(grant));
        return biz.offer("s", grant, file, System.currentTimeMillis() + 600000);
    }

    @org.junit.jupiter.api.extension.ExtendWith(PreviewSampleFixture.class)
    @Test
    void standaloneSampleOpensAndClosesWithSessionUrl() {
        grant.setSampleKey("survey.docx");
        values.put("file-preview:session:s", JSON.toJSONString(grant));
        var sample = PreviewSamples.file(grant);
        String handle = biz.offer("s", grant, sample, System.currentTimeMillis() + 600000);
        assertNotNull(handle);
        var result = biz.open(handle, false, false);
        assertEquals("survey.docx", JSON.parseObject(body).getString("name"));
        assertEquals("https://files.example/api/base/admin/fileSave/getPreviewFile/s", JSON.parseObject(body).getString("url"));
        assertTrue(biz.close(result.closeHandle()));
        verify(files, never()).getById("f");
    }

    @Test
    void singleTenantDocxOmitsTenantHeader() {
        when(faSetting.isTenantEnabled()).thenReturn(false);
        grant.setTenantId(null);
        file.setExt("docx");
        file.setOriginalFilename("日报.docx");
        file.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        config.setFormats(Set.of("docx"));
        String handle = offer();
        assertNotNull(handle);
        assertEquals("viewer", biz.open(handle, false, false).engine());
        assertEquals("", JSON.parseObject(body).getString("tenant"));
        assertNull(tenant);
        assertNull(TenantContext.getTenantId());
        assertNull(grant.getTenantId());
        file.setCrtUser("other");
        assertNull(offer());
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
    }

    @Test
    void rejectInvalidOrMissingTenantAndStaleHandleAfterModeChange() {
        grant.setTenantId("bad tenant");
        assertNull(offer());
        grant.setTenantId(null);
        assertNull(offer());
        when(faSetting.isTenantEnabled()).thenReturn(false);
        String handle = offer();
        assertNotNull(handle);
        when(faSetting.isTenantEnabled()).thenReturn(true);
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        assertNull(body);
    }

    @Test
    void optionalReaderRequiresAllFourSettings() {
        assertFalse(new FileReaderProperties().configured());
        assertTrue(config.configured());
        String endpoint = config.getEndpoint();
        config.setEndpoint("");
        assertNull(offer());
        config.setEndpoint(endpoint);
        config.setOrigin("https://user@files.example");
        assertNull(offer());
        config.setOrigin("https://files.example");
        config.setAppId("");
        assertNull(offer());
        config.setAppId("admin");
        config.setAppKey("short");
        assertNull(offer());
        assertNull(body);
    }

    @Test
    void defaultAndIneligibleResourcesNeverAllocateViewer() {
        config.setFormats(Set.of());
        assertNull(offer());
        config.setFormats(Set.of("pdf"));
        config.setUsers(Set.of("another"));
        assertNull(offer());
        config.setUsers(Set.of());
        file.setSize(8388609L);
        assertNull(offer());
        file.setSize(1L);
        file.setCrtUser("another");
        assertNull(offer());
        file.setCrtUser("u");
        file.setExt("ofd");
        assertNull(offer());
        file.setExt("pdf");
        grant.setDownloadAllowed(false);
        assertNull(offer());
        assertNull(body);
    }

    @Test
    void hiddenDownloadDoesNotChangeOriginalGrant() {
        biz.open(offer(), false, true);
        assertFalse(JSON.parseObject(body).getJSONObject("permissions").getBooleanValue("allowDownload"));
        assertTrue(grant.isDownloadAllowed());
    }

    @Test
    void contractAndCloseRetry() {
        var result = biz.open(offer(), true, false);
        assertEquals("viewer", result.engine());
        assertEquals("/view/0123456789abcdef", result.entry());
        assertEquals("Bearer " + config.getAppKey(), auth);
        var json = JSON.parseObject(body);
        assertEquals("https://files.example/api/base/admin/fileSave/getPreviewFile/s", json.getString("url"));
        assertEquals("compact", json.getJSONObject("viewer").getString("mode"));
        assertEquals("测试/u", json.getJSONObject("watermark").getString("text"));
        assertTrue(json.getJSONObject("permissions").getBooleanValue("allowOriginal"));
        assertFalse(JSON.toJSONString(result).contains(config.getAppKey()));
        assertFalse(JSON.toJSONString(result).contains("files.example"));
        deleteStatus = 503;
        assertFalse(biz.close(result.closeHandle()));
        deleteStatus = 204;
        biz.cleanup();
        assertEquals("/api/previews/0123456789abcdef", deleted);
        assertTrue(active.isEmpty());
        assertTrue(biz.close(result.closeHandle()));
    }

    @Test
    void removedSessionTriggersRevocation() {
        biz.open(offer(), false, false);
        values.clear();
        biz.cleanup();
        assertTrue(active.isEmpty());
        assertNotNull(deleted);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 415, 502, 503})
    void technicalFailuresRejectPreview(int code) {
        status = code;
        String handle = offer();
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 302, 200})
    void rejectedOrUntrustedEntryNeverFallsBack(int code) {
        status = code;
        response = response.replace("/view/", "//example.org/");
        assertThrows(BuzzException.class, () -> biz.open(offer(), false, false));
    }

    @Test
    void invalidOrChangedAuthorizationBlocksPreview() {
        String handle = offer();
        assertThrows(BuzzException.class, () -> biz.open("a".repeat(32), false, false));
        TenantContext.setTenantId("other");
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        BaseContextHandler.remove();
        when(files.getById("f")).thenReturn(null);
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        when(files.getById("f")).thenReturn(file);
        values.remove("file-preview:session:s");
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        assertNull(body);
    }

    @Test
    void timeoutFailsWithoutRetryingCreation() {
        config.setTimeoutSeconds(1);
        status = -1;
        assertThrows(BuzzException.class, () -> biz.open(offer(), false, false));
        assertNotNull(body);
        assertTrue(active.isEmpty());
    }

    @Test
    void nearExpiryAndConcurrentRequestsDoNotStartAnotherSession() {
        String handle = offer();
        String shortHandle = biz.offer("s", grant, file, System.currentTimeMillis() + 20000);
        assertThrows(BuzzException.class, () -> biz.open(shortHandle, false, false));
        when(gate.setIfAbsent(eq("1"), any(Duration.class))).thenReturn(false);
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        config.setFormats(Set.of());
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        assertNull(body);
    }

    @Test
    void temporaryWordUsesAuthorizedSessionAndExpiresWithoutPermanentUpload() throws Exception {
        var tickets = new FilePreviewTicketBiz();
        tickets.faRedisUtils = redis;
        tickets.fileReaderBiz = biz;
        tickets.readerProperties = config;
        config.setFormats(Set.of("docx"));
        when(faSetting.isTenantEnabled()).thenReturn(false);
        BaseContextHandler.setUserId("u");
        BaseContextHandler.setName("测试");
        byte[] bytes = { 1, 2, 3 };
        var resource = tickets.previewWord("日报.docx", bytes);
        var handle = resource.getReaderHandle();
        assertNotNull(handle);
        TenantContext.setTenantId("other");
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        TenantContext.clear();
        assertEquals("viewer", biz.open(handle, false, false).engine());
        String session = resource.getPreviewUrl().substring(FilePreviewTicketBiz.PREVIEW_FILE_PATH.length());
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        var attrs = new org.springframework.web.context.request.ServletRequestAttributes(
                new org.springframework.mock.web.MockHttpServletRequest(), response);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attrs);
        try {
            tickets.downloadBySession(session);
            assertArrayEquals(bytes, response.getContentAsByteArray());
            values.remove("file-preview:session:" + session);
            assertThrows(BuzzException.class, () -> tickets.downloadBySession(session));
            assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
        assertThrows(BuzzException.class, () -> tickets.previewWord("空.docx", new byte[0]));
        verifyNoInteractions(files);
    }

    @Test
    void exchangeOffersHandleWithoutChangingOriginalStream() {
        FilePreviewTicketBiz tickets = new FilePreviewTicketBiz();
        tickets.faRedisUtils = redis;
        tickets.fileSaveBiz = files;
        tickets.fileReaderBiz = biz;
        tickets.readerProperties = config;
        when(gate.getAndDelete()).thenReturn(JSON.toJSONString(grant), null);
        var resource = tickets.exchangeTicket("ticket", true);
        assertNotNull(resource.getReaderHandle());
        assertNull(body);
        assertThrows(BuzzException.class, () -> tickets.exchangeTicket("ticket", true));
        var result = biz.open(resource.getReaderHandle(), false, false);
        assertEquals("viewer", result.engine());
        assertEquals(config.getOrigin() + resource.getPreviewUrl(), JSON.parseObject(body).getString("url"));
    }

    @Test
    void diskPreviewRechecksMembershipAndRevokesActiveReaders() {
        var disk = mock(DiskPreviewAccess.class);
        when(access.getIfAvailable()).thenReturn(disk);
        grant.setStoreFileId(23);
        file.setCrtUser("another");
        doAnswer(call -> {
            assertEquals("u", BaseContextHandler.getUserId());
            assertEquals("t", TenantContext.getTenantId());
            return null;
        }).when(disk).checkPreviewAccess(23, "f");
        String handle = offer();
        assertEquals("viewer", biz.open(handle, false, false).engine());
        verify(disk, times(2)).checkPreviewAccess(23, "f");
        assertNull(BaseContextHandler.getUserId());
        doThrow(new BuzzException("已撤权")).when(disk).checkPreviewAccess(23, "f");
        assertThrows(BuzzException.class, () -> biz.open(handle, false, false));
        biz.cleanup();
        assertNotNull(deleted);
        assertTrue(active.isEmpty());
        assertNull(TenantContext.getTenantId());
        assertNull(BaseContextHandler.getUserId());
    }

    @Test
    void diskStreamFailsClosedWithoutDiskModule() {
        FilePreviewTicketBiz tickets = new FilePreviewTicketBiz();
        tickets.faRedisUtils = redis;
        tickets.fileReaderBiz = biz;
        tickets.fileSaveBiz = files;
        grant.setStoreFileId(23);
        offer();
        assertThrows(BuzzException.class, () -> tickets.downloadBySession("s"));
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @ValueSource(strings = {"doc", "docx", "xls", "xlsx", "ppt", "pptx"})
    void officeUsesSelectedFormatAndServerVersion(String ext) {
        file.setExt(ext);
        file.setOriginalFilename("报告." + ext);
        file.setContentType("application/octet-stream");
        file.setMd5("a".repeat(32));
        assertNotNull(offer()); // 未配置白名单时从服务端发现格式。
        config.setFormats(Set.of("pdf"));
        assertNull(offer());
        config.setFormats(Set.of(ext));
        assertEquals("viewer", biz.open(offer(), true, false).engine());
        var request = JSON.parseObject(body);
        assertEquals(file.getMd5(), request.getString("version"));
        var viewer = request.getJSONObject("viewer");
        assertEquals("compact", viewer.getString("mode"));
        assertEquals(ext.startsWith("xls") ? "table" : null, viewer.getString("excelMode"));
        file.setContentType("application/pdf");
        assertNull(offer());
    }

    @Test
    void spreadsheetRespectsPrintPolicyAndVersionChange() {
        file.setExt("XLSX");
        file.setOriginalFilename("预算.XLSX");
        file.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        config.setFormats(Set.of("xlsx"));
        biz.open(offer(), false, true);
        assertEquals("pdf", JSON.parseObject(body).getJSONObject("viewer").getString("excelMode"));
        assertFalse(JSON.parseObject(body).containsKey("version"));
        file.setCrtTime(new java.util.Date(123));
        biz.open(offer(), false, false);
        assertEquals("123", JSON.parseObject(body).getString("version"));
        file.setUpdTime(new java.util.Date(12345));
        config.setExcelMode("pdf");
        biz.open(offer(), false, false);
        assertEquals("pdf", JSON.parseObject(body).getJSONObject("viewer").getString("excelMode"));
        assertEquals("12345", JSON.parseObject(body).getString("version"));
        file.setOriginalFilename("预算.xls");
        assertNull(offer());
    }

    @Test
    void legacyReaderUsesConfiguredTenantAndNoApplicationHeaders() {
        config.setSource("legacy");
        config.setTenant("t");
        config.setKey(java.util.UUID.randomUUID().toString());
        config.setAppId(null);
        assertNull(offer()); // 应用密钥未清空，不能回退。
        config.setAppKey(null);
        grant.setTenantId("other");
        assertNull(offer());
        when(faSetting.isTenantEnabled()).thenReturn(false);
        grant.setTenantId(null);
        file.setSize(8388609L);
        assertNull(offer());
        file.setSize(1024L);
        var result = biz.open(offer(), false, false);
        assertEquals("Bearer " + config.getKey(), auth);
        assertNull(app);
        assertNull(tenant);
        assertEquals("t", JSON.parseObject(body).getString("tenant"));
        assertEquals("legacy", JSON.parseObject(body).getString("source"));
        assertNull(TenantContext.getTenantId());
        assertTrue(biz.close(result.closeHandle()));
    }
}
