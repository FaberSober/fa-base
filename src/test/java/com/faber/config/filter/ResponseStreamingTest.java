package com.faber.config.filter;

import com.faber.core.config.filter.wrapper.BodyHttpServletResponseWrapper;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import com.faber.api.base.admin.biz.ConfigSysBiz;
import com.faber.api.base.admin.biz.LogApiBiz;
import com.faber.core.vo.config.FaConfig;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResponseStreamingTest {
    @Test
    void bulkWritesReachContainerImmediatelyWithoutAccumulatingFile() throws Exception {
        long[] sent = {0};
        ServletOutputStream sink = new ServletOutputStream() {
            public void write(int b) { sent[0]++; }
            public void write(byte[] bytes, int offset, int length) { sent[0] += length; }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) {}
        };
        var response = new MockHttpServletResponse() {
            @Override public ServletOutputStream getOutputStream() { return sink; }
        };
        var wrapped = new BodyHttpServletResponseWrapper(response, 16384, () -> false);
        var stream = wrapped.getOutputStream();
        assertTrue(stream.isReady());
        assertThrows(IllegalStateException.class, wrapped::getWriter);
        byte[] chunk = new byte[65536];
        for (int i = 1; i <= 1600; i++) {
            stream.write(chunk);
            assertEquals((long) i * chunk.length, sent[0]);
        }
        assertEquals(100L * 1024 * 1024, wrapped.size());
        assertEquals("", wrapped.capturedBody());
        assertFalse(wrapped.isTruncated());
    }

    @Test
    void resetAndErrorDiscardCapturedBytes() throws Exception {
        var response = new MockHttpServletResponse();
        response.setCharacterEncoding("UTF-8");
        var wrapped = new BodyHttpServletResponseWrapper(response, 3, () -> true);
        var stream = wrapped.getOutputStream();
        stream.write("中".getBytes(StandardCharsets.UTF_8));
        assertEquals("中", wrapped.capturedBody());
        stream.write(1);
        assertTrue(wrapped.isTruncated());
        wrapped.resetBuffer();
        assertFalse(wrapped.isTruncated());
        stream.write('x');
        assertEquals("x", wrapped.capturedBody());
        wrapped.sendError(400);
        assertEquals("", wrapped.capturedBody());
        assertEquals(400, response.getStatus());
    }

    @Test
    void writerCountsEncodedBytesAndPreservesContainerFlush() throws Exception {
        var response = new MockHttpServletResponse();
        response.setCharacterEncoding("UTF-8");
        var wrapped = new BodyHttpServletResponseWrapper(response, 20, () -> true);
        var writer = wrapped.getWriter();
        assertThrows(IllegalStateException.class, wrapped::getOutputStream);
        writer.write("旧");
        wrapped.resetBuffer();
        writer.write("中文");
        wrapped.finishWriter();
        assertFalse(response.isCommitted());
        assertEquals(6, wrapped.size());
        assertEquals("中文", wrapped.capturedBody());
        writer.flush();
        assertEquals("中文", response.getContentAsString());
    }

    @Test
    void asynchronousStreamRemainsWritableAfterFilterChainReturns() throws Exception {
        var filter = new RequestAgainFilter();
        filter.configSysBiz = mock(ConfigSysBiz.class);
        when(filter.configSysBiz.getConfig()).thenReturn(new FaConfig());
        filter.logApiBiz = mock(LogApiBiz.class);
        var request = new MockHttpServletRequest("GET", "/api/stream");
        request.setAsyncSupported(true);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/stream");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            res.setContentType("text/event-stream");
            req.startAsync(req, res);
            res.getOutputStream().write('a');
            res.flushBuffer();
            assertEquals("a", response.getContentAsString());
        });
        var async = request.getAsyncContext();
        async.getResponse().getOutputStream().write('b');
        async.complete();
        assertEquals("ab", response.getContentAsString());
        verifyNoInteractions(filter.logApiBiz);
    }
}
