package com.faber.api.base.admin.service;

import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PreviewPdfServiceTest {
    private final GotenbergClient converter = mock(GotenbergClient.class);
    private final PreviewPdfService service = new PreviewPdfService(converter, "test", 1);
    private final byte[] result = "%PDF-test".getBytes();

    @Test void pdfBypassesConversionAndRejectsUnsupportedData() {
        assertSame(result, service.pdf(null, "pdf", result));
        assertThrows(BuzzException.class, () -> service.pdf(null, "pdf", new byte[]{1}));
        assertThrows(BuzzException.class, () -> service.pdf(null, "zip", result));
        assertThrows(BuzzException.class, () -> service.pdf(null, "docx", new byte[PreviewPdfService.LIMIT + 1]));
        verifyNoInteractions(converter);
    }

    @Test void versionTenantAndFormatArePartOfCacheIdentity() {
        when(converter.convert(any(), anyString(), anyInt(), isNull())).thenReturn(result);
        for (int i = 0; i < 2; i++) {
            assertArrayEquals(result, service.pdf("a", "docx", new byte[]{1}));
        }
        service.pdf("b", "docx", new byte[]{1});
        service.pdf("a", "docx", new byte[]{2});
        service.pdf("a", "pptx", new byte[]{1});
        verify(converter, times(4)).convert(any(), anyString(), eq(PreviewPdfService.LIMIT), isNull());
    }

    @Test void failedLoadsReleaseSlotsAndCanBeRetried() {
        when(converter.convert(any(), anyString(), anyInt(), isNull()))
                .thenThrow(new BuzzException("转换失败")).thenReturn(result);
        assertThrows(BuzzException.class, () -> service.pdf("a", "docx", new byte[]{1}));
        assertArrayEquals(result, service.pdf("a", "docx", new byte[]{1}));
    }

    @Test void concurrentIdenticalInputsShareWorkAndUnrelatedLoadIsBounded() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(converter.convert(any(), anyString(), anyInt(), isNull())).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> service.pdf("a", "doc", new byte[]{1}));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            var same = pool.submit(() -> service.pdf("a", "doc", new byte[]{1}));
            assertThrows(BuzzException.class, () -> service.pdf("a", "doc", new byte[]{2}));
            release.countDown();
            assertArrayEquals(result, first.get(5, TimeUnit.SECONDS));
            assertArrayEquals(result, same.get(5, TimeUnit.SECONDS));
            verify(converter).convert(any(), eq("doc"), anyInt(), isNull());
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
