package com.faber.api.base.admin.biz;

import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.api.base.admin.rest.FileSaveController;
import com.faber.api.base.admin.service.GotenbergClient;
import com.faber.api.base.admin.service.PreviewPdfService;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class FilePreviewPdfTest {
    private final FilePreviewTicketBiz biz = new FilePreviewTicketBiz();
    private final FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
    private final FileSave file = new FileSave();
    private final byte[] pdf = "%PDF-example".getBytes();
    private final String key = FilePreviewTicketBiz.SESSION_KEY_PREFIX + "test";

    private final DiskPreviewAccess access = mock(DiskPreviewAccess.class);

    @BeforeEach void setup(@TempDir Path dir) throws Exception {
        BaseContextHandler.setUserId("u");
        TenantContext.setTenantId("t");
        biz.diskAccess = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(biz.diskAccess.getIfAvailable()).thenReturn(access);
        biz.fileSaveBiz = mock(FileSaveBiz.class);
        biz.faRedisUtils = mock(FaRedisUtils.class);
        biz.readerProperties = new FileReaderProperties();
        biz.readerProperties.setFormats(Set.of("pdf", "docx"));
        biz.previewPdfService = new PreviewPdfService(mock(GotenbergClient.class), "test", 1);
        grant.setUserId("u");
        grant.setTenantId("t");
        grant.setDownloadAllowed(true);
        grant.setPdfEnabled(true);
        grant.setFileId("f");
        file.setId("f");
        file.setOriginalFilename("test.pdf");
        file.setExt("pdf");
        file.setCrtUser("u");
        file.setPlatform("local-disk");
        file.setSize((long) pdf.length);
        when(biz.faRedisUtils.getStr(key)).thenAnswer(i -> JSON.toJSONString(grant));
        when(biz.fileSaveBiz.getById("f")).thenReturn(file);
        when(biz.fileSaveBiz.getFileObj(file)).thenReturn(Files.write(dir.resolve("a.pdf"), pdf).toFile());
    }

    @AfterEach void resetContext() {
        BaseContextHandler.setUserId(null);
        TenantContext.setTenantId(null);
    }

    @Test void ticketOffersPdfSessionWithoutStandaloneService() {
        var redisson = mock(RedissonClient.class);
        @SuppressWarnings("unchecked")
        RBucket<String> bucket = mock(RBucket.class);
        when(biz.faRedisUtils.getRedisson()).thenReturn(redisson);
        when(biz.faRedisUtils.buildKey("file-preview:ticket:once")).thenReturn("once");
        when(redisson.<String>getBucket("once")).thenReturn(bucket);
        grant.setPdfEnabled(false);
        when(bucket.getAndDelete()).thenReturn(JSON.toJSONString(grant));
        var disk = biz.exchangeDiskPreview("once", 8);
        assertNotNull(disk.getPdfSession());
        verify(access).checkPreviewAccess(8, "f");
        var resource = biz.exchangeTicket("once");
        assertNotNull(resource.getPdfSession());
        assertEquals(FilePreviewTicketBiz.PREVIEW_FILE_PATH + resource.getPdfSession(), resource.getPreviewUrl());
        biz.readerProperties.setFormats(Set.of("docx"));
        assertThrows(BuzzException.class, () -> biz.exchangeTicket("once"));
        biz.readerProperties.setFormats(Set.of("zip", "xlsx"));
        file.setExt("zip");
        file.setOriginalFilename("files.zip");
        var archive = biz.exchangeTicket("once");
        assertNotNull(archive.getEmbeddedSession());
        assertNull(archive.getPdfSession());
        file.setExt("xlsx");
        file.setOriginalFilename("book.xlsx");
        assertNotNull(biz.exchangeTicket("once").getEmbeddedSession());
        biz.readerProperties.setExcelMode("pdf");
        assertNull(biz.exchangeTicket("once").getEmbeddedSession());
        assertNotNull(biz.exchangeTicket("once").getPdfSession());
    }

    @Test void officeEndpointCachesConversionButAlwaysChecksSession(@TempDir Path dir) throws Exception {
        String endpoint = System.getenv("FA_TEST_GOTENBERG");
        GotenbergClient converter;
        byte[] input;
        if (endpoint == null) {
            converter = mock(GotenbergClient.class);
            when(converter.convert(any(), eq("docx"), anyInt(), isNull())).thenReturn(pdf);
            input = "fixture".getBytes();
        } else {
            converter = spy(new GotenbergClient(endpoint));
            input = Files.readAllBytes(Path.of(System.getenv("FA_TEST_DOCX")));
        }
        biz.previewPdfService = new PreviewPdfService(converter, "test", 1);
        file.setOriginalFilename("sample.docx");
        file.setExt("docx");
        file.setSize((long) input.length);
        var local = Files.write(dir.resolve("sample.docx"), input);
        when(biz.fileSaveBiz.getFileObj(file)).thenReturn(local.toFile());
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        var mvc = standaloneSetup(controller).build();
        for (int i = 0; i < 2; i++) {
            var response = mvc.perform(get("/api/base/admin/fileSave/getPreviewPdf")
                    .header("X-Preview-Session", "test")).andExpect(status().isOk())
                    .andExpect(content().contentType("application/pdf")).andReturn().getResponse();
            assertTrue(response.getContentAsString().startsWith("%PDF-"));
        }
        verify(converter).convert(any(), eq("docx"), eq(PreviewPdfService.LIMIT), isNull());
        when(biz.faRedisUtils.getStr(key)).thenReturn(null);
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
    }

    @Test void endpointReturnsOnlyPdfAndPrivateHeaders() throws Exception {
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        standaloneSetup(controller).build().perform(get("/api/base/admin/fileSave/getPreviewPdf")
                .header("X-Preview-Session", "test")).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf")).andExpect(content().bytes(pdf))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test void accessDeniedBeforeReadingSource() {
        assertThrows(BuzzException.class, () -> biz.previewPdf("expired"));
        grant.setPdfEnabled(false);
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        grant.setPdfEnabled(true);
        grant.setDownloadAllowed(false);
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        grant.setDownloadAllowed(true);
        grant.setTenantId("other");
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        grant.setTenantId("t");
        BaseContextHandler.setUserId("other");
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        BaseContextHandler.setUserId("u");
        file.setCrtUser("other");
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        verify(biz.fileSaveBiz, never()).getFileObj(any(FileSave.class));
    }

    @Test void quickPreviewRechecksOwnerAndDiskRightsBeforeStreaming() {
        file.setCrtUser("other");
        assertThrows(BuzzException.class, () -> biz.downloadBySession("test"));
        grant.setStoreFileId(1);
        BaseContextHandler.setUserId(null);
        TenantContext.setTenantId(null);
        doAnswer(i -> {
            assertEquals("u", BaseContextHandler.getUserId());
            assertEquals("t", TenantContext.getTenantId());
            throw new BuzzException("已撤销");
        }).when(access).checkPreviewAccess(1, "f");
        assertThrows(BuzzException.class, () -> biz.downloadBySession("test"));
        verify(access).checkPreviewAccess(1, "f");
        assertNull(BaseContextHandler.getUserId());
        assertNull(TenantContext.getTenantId());
        verify(biz.fileSaveBiz, never()).getFileObj(any(FileSave.class));
    }

    @Test void quickPreviewRejectsWrongTenantAndMissingDiskModule() {
        TenantContext.setTenantId("other");
        assertThrows(BuzzException.class, () -> biz.downloadBySession("test"));
        TenantContext.setTenantId("t");
        grant.setStoreFileId(1);
        when(biz.diskAccess.getIfAvailable()).thenReturn(null);
        assertThrows(BuzzException.class, () -> biz.downloadBySession("test"));
        verify(biz.fileSaveBiz, never()).getFileObj(any(FileSave.class));
    }

    @Test void temporaryWordUsesExpiringPreviewUrlWithoutPermanentUpload() throws Exception {
        var cache = new java.util.HashMap<String, String>();
        doAnswer(call -> cache.put(call.getArgument(0), call.getArgument(1)))
                .when(biz.faRedisUtils).set(anyString(), anyString(), anyLong(), any());
        when(biz.faRedisUtils.getStr(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        byte[] bytes = "word".getBytes();
        var resource = biz.previewWord("报告.docx", bytes);
        assertNotNull(resource.getPdfSession());
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        BaseContextHandler.setUserId(null);
        TenantContext.setTenantId(null);
        standaloneSetup(controller).build().perform(get(resource.getPreviewUrl()))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes));
        cache.remove("file-preview:word:" + resource.getFileId());
        assertThrows(BuzzException.class, () -> biz.downloadBySession(resource.getPdfSession()));
        verifyNoInteractions(biz.fileSaveBiz);
    }

    @Test void diskRecheckedBeforeReturningResult() {
        grant.setStoreFileId(1);
        doNothing().doThrow(new BuzzException("已撤销")).when(access).checkPreviewAccess(any(), any());
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
        verify(access, times(2)).checkPreviewAccess(any(), any());
    }

    @Test void sessionExpiringDuringConversionDoesNotReturnBytes() {
        when(biz.faRedisUtils.getStr(key)).thenReturn(JSON.toJSONString(grant), (String) null);
        assertThrows(BuzzException.class, () -> biz.previewPdf("test"));
    }

    @Test void archiveRequiresMatchingSessionAndRechecksOnMemberAccess(@TempDir Path dir) throws Exception {
        byte[] data = com.faber.api.base.admin.service.PreviewArchiveTest.zip("readme.md", "fake.xlsx");
        file.setOriginalFilename("docs.zip");
        file.setExt("zip");
        file.setSize((long) data.length);
        biz.readerProperties.setFormats(Set.of("zip"));
        grant.setPdfEnabled(false);
        grant.setEmbeddedExt("zip");
        when(biz.fileSaveBiz.getFileObj(file)).thenReturn(Files.write(dir.resolve("docs.zip"), data).toFile());
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        var mvc = standaloneSetup(controller).build();
        String revision = biz.previewArchive("test").revision();
        mvc.perform(get("/api/base/admin/fileSave/getPreviewArchive").header("X-Preview-Session", "test"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.revision").value(revision));
        mvc.perform(get("/api/base/admin/fileSave/getPreviewMember").header("X-Preview-Session", "test")
                .param("index", "0").param("revision", revision))
                .andExpect(status().isOk()).andExpect(content().bytes("readme.md".getBytes()))
                .andExpect(header().string("Cache-Control", "private, no-store"));
        assertThrows(BuzzException.class, () -> biz.previewMember("test", revision, 1));
        assertThrows(BuzzException.class, () -> biz.previewSheet("test"));
        assertThrows(BuzzException.class, () -> biz.previewMember("expired", revision, 0));
        grant.setStoreFileId(5);
        doNothing().doThrow(new BuzzException("已撤销")).when(access).checkPreviewAccess(any(), any());
        assertThrows(BuzzException.class, () -> biz.previewMember("test", revision, 0));
    }

    @Test void sheetEndpointRejectsWrongSource(@TempDir Path dir) throws Exception {
        file.setOriginalFilename("sample.csv");
        file.setExt("csv");
        biz.readerProperties.setFormats(Set.of("csv"));
        byte[] data = "a,b".getBytes();
        file.setSize((long) data.length);
        when(biz.fileSaveBiz.getFileObj(file)).thenReturn(Files.write(dir.resolve("sample.csv"), data).toFile());
        assertThrows(BuzzException.class, () -> biz.previewSheet("test"));
        grant.setEmbeddedExt("csv");
        assertArrayEquals(data, biz.previewSheet("test"));
        file.setExt("zip");
        assertThrows(BuzzException.class, () -> biz.previewSheet("test"));
    }

    @org.junit.jupiter.api.extension.ExtendWith(PreviewSampleFixture.class)
    @Test void publicSampleServesOnlyPackagedExamples() throws Exception {
        BaseContextHandler.setUserId(null);
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        var mvc = standaloneSetup(controller).build();
        String path = "/api/base/admin/fileSave/previewSample/";
        mvc.perform(get(path + "sample.pdf").param("v", "1"))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(PreviewSamples.resource("sample.pdf").getContentAsByteArray()));
        mvc.perform(get(path + "application.yml")).andExpect(status().isNotFound());
        mvc.perform(get(path + "f")).andExpect(status().isNotFound());
        verifyNoInteractions(access);
    }

    @Test void samplesAreAuthenticatedAndNeverAcceptPaths() {
        for (String key : new String[]{"../application.yml", "http://other/file.pdf", "unknown.pdf"}) {
            assertThrows(BuzzException.class, () -> biz.previewSample(key));
        }
        BaseContextHandler.setUserId(null);
        assertThrows(BuzzException.class, () -> biz.previewSample("sample.pdf"));
        verifyNoInteractions(access);
    }

    @org.junit.jupiter.api.extension.ExtendWith(PreviewSampleFixture.class)
    @Test void sampleSessionsSupportLocalConversionAndDownload() throws Exception {
        biz.readerProperties.setFormats(null);
        var cache = new java.util.HashMap<String, String>();
        doAnswer(call -> cache.put(call.getArgument(0), call.getArgument(1)))
                .when(biz.faRedisUtils).set(anyString(), anyString(), anyLong(), any());
        when(biz.faRedisUtils.getStr(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        var archive = biz.previewSample("field.zip");
        assertFalse(biz.previewArchive(archive.getEmbeddedSession()).entries().isEmpty());
        for (String key : new String[]{"minutes.doc", "survey.docx", "route.ppt", "review.pptx"}) {
            assertNotNull(biz.previewSample(key).getPdfSession());
        }
        verifyNoInteractions(access);
        var external = biz.previewSample("sample.pdf");
        var controller = new FileSaveController();
        ReflectionTestUtils.setField(controller, "filePreviewTicketBiz", biz);
        var mvc = standaloneSetup(controller).build();
        var expected = PreviewSamples.resource("sample.pdf").getContentAsByteArray();
        assertTrue(external.isDownloadAllowed());
        mvc.perform(get(external.getPreviewUrl())).andExpect(status().isOk()).andExpect(content().bytes(expected));
        mvc.perform(get(external.getDownloadUrl())).andExpect(status().isOk()).andExpect(content().bytes(expected));
    }
}
