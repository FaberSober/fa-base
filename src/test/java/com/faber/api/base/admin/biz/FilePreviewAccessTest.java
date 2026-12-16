package com.faber.api.base.admin.biz;

import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import com.faber.core.utils.FaFileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FilePreviewAccessTest {

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void validSessionSupportsRangeWithoutLoginAndPreservesNoStoreAfterResponseReset() throws Exception {
        FilePreviewTicketBiz biz = createBiz();
        FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
        grant.setFileId("file-1");
        grant.setUserId("u");
        grant.setDownloadAllowed(true);
        when(biz.faRedisUtils.getStr("file-preview:session:valid-session")).thenReturn(JSON.toJSONString(grant));
        FileSave file = file();
        when(biz.fileSaveBiz.getById("file-1")).thenReturn(file);
        Path temporaryFile = Files.createTempFile("preview-test-", ".txt");
        try {
            Files.writeString(temporaryFile, "0123456789", StandardCharsets.UTF_8);
            when(biz.fileSaveBiz.getFileObj(file)).thenReturn(temporaryFile.toFile());
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Range", "bytes=2-5");
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

            biz.downloadBySession("valid-session");

            assertEquals(206, response.getStatus());
            assertEquals("2345", response.getContentAsString());
            assertEquals("bytes 2-5/10", response.getHeader("Content-Range"));
            assertEquals("private, no-store", response.getHeader("Cache-Control"));
            assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
            assertFalse(Files.exists(temporaryFile));
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    @Test
    void invalidSessionAndDeniedDownloadNeverReadFile() {
        FilePreviewTicketBiz biz = createBiz();
        assertThrows(BuzzException.class, () -> biz.downloadBySession("expired-session"));
        assertThrows(BuzzException.class, () -> biz.thumbnailBySession("expired-session"));
        FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
        grant.setFileId("file-1");
        grant.setUserId("u");
        grant.setDownloadAllowed(false);
        when(biz.faRedisUtils.getStr("file-preview:session:preview-only")).thenReturn(JSON.toJSONString(grant));
        assertThrows(BuzzException.class, () -> biz.downloadFileBySession("preview-only"));
        verifyNoInteractions(biz.fileSaveBiz);
    }

    @Test
    void exchangedTicketCannotBeReused() {
        FilePreviewTicketBiz biz = createBiz();
        RedissonClient redisson = mock(RedissonClient.class);
        @SuppressWarnings("unchecked")
        RBucket<String> bucket = mock(RBucket.class);
        when(biz.faRedisUtils.getRedisson()).thenReturn(redisson);
        when(biz.faRedisUtils.buildKey("file-preview:ticket:once")).thenReturn("redis-ticket-key");
        when(redisson.<String>getBucket("redis-ticket-key")).thenReturn(bucket);
        FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
        grant.setFileId("file-1");
        grant.setUserId("u");
        grant.setDownloadAllowed(true);
        when(bucket.getAndDelete()).thenReturn(JSON.toJSONString(grant), null);
        when(biz.fileSaveBiz.getById("file-1")).thenReturn(file());

        long before = System.currentTimeMillis();
        var resource = biz.exchangeTicket("once");
        assertTrue(resource.getPreviewUrl().startsWith("/api/base/admin/fileSave/getPreviewFile/"));
        String session = resource.getPreviewUrl().substring(resource.getPreviewUrl().lastIndexOf('/') + 1);
        assertEquals("/api/base/admin/fileSave/getPreviewThumbnail/" + session, resource.getThumbnailUrl());
        assertTrue(resource.getExpiresAt() >= before + 600000);
        assertTrue(resource.getExpiresAt() <= System.currentTimeMillis() + 600000);
        assertThrows(BuzzException.class, () -> biz.exchangeTicket("once"));
    }

    @Test
    void thumbnailUsesOnlySessionBoundFileAndDoesNotRequireDownloadPermission() throws Exception {
        FilePreviewTicketBiz biz = createBiz();
        FilePreviewTicketBiz.PreviewGrant grant = new FilePreviewTicketBiz.PreviewGrant();
        grant.setFileId("file-1");
        grant.setUserId("u");
        grant.setDownloadAllowed(false);
        when(biz.faRedisUtils.getStr("file-preview:session:thumbnail")).thenReturn(JSON.toJSONString(grant));
        when(biz.fileSaveBiz.getById("file-1")).thenReturn(file());
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest(), response));

        biz.thumbnailBySession("thumbnail");

        verify(biz.fileSaveBiz).getFilePreview("file-1");
        verify(biz.fileSaveBiz, never()).getFileObj(any(FileSave.class));
        assertEquals("private, no-store", response.getHeader("Cache-Control"));
        assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
    }

    @Test
    void mediaRangeMatchesActualBytesDuringPlaybackAndSeeking() throws Exception {
        int chunk = 2 * 1024 * 1024;
        Path media = Files.createTempFile("preview-range-", ".mp4");
        try {
            byte[] bytes = new byte[chunk + 7];
            bytes[chunk + 6] = 42;
            Files.write(media, bytes);
            var first = readRange(media, "bytes=0-");
            assertEquals(206, first.getStatus());
            assertEquals("video/mp4", first.getContentType());
            assertEquals("bytes 0-2097151/2097159", first.getHeader("Content-Range"));
            assertEquals(chunk, first.getContentLengthLong());
            assertEquals(chunk, first.getContentAsByteArray().length);
            assertEquals(7, readRange(media, "bytes=2097152-").getContentAsByteArray().length);
            assertArrayEquals(new byte[]{42}, readRange(media, "bytes=-1").getContentAsByteArray());
            assertEquals(1, readRange(media, "bytes=0-0").getContentAsByteArray().length);
            var invalid = readRange(media, "bytes=2097159-");
            assertEquals(416, invalid.getStatus());
            assertEquals("bytes */2097159", invalid.getHeader("Content-Range"));
        } finally {
            Files.deleteIfExists(media);
        }
    }

    private MockHttpServletResponse readRange(Path file, String range) throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader("Range", range);
        var response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        FaFileUtils.downloadFileShard(file.toFile(), "video.mp4");
        return response;
    }

    private FilePreviewTicketBiz createBiz() {
        FilePreviewTicketBiz biz = new FilePreviewTicketBiz();
        biz.readerProperties = new FileReaderProperties();
        biz.faRedisUtils = mock(FaRedisUtils.class);
        biz.fileSaveBiz = mock(FileSaveBiz.class);
        return biz;
    }

    private FileSave file() {
        FileSave file = new FileSave();
        file.setId("file-1");
        file.setCrtUser("u");
        file.setOriginalFilename("document.txt");
        file.setPlatform("qiniu-1");
        return file;
    }
}
