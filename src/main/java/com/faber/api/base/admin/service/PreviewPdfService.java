package com.faber.api.base.admin.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.faber.core.exception.BuzzException;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.util.concurrent.UncheckedExecutionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** 仅在宿主完成授权后调用。进程内缓存转换产物，不存凭证、文件名或源文档。 */
@Service
public class PreviewPdfService {
    public static final int LIMIT = 8 * 1024 * 1024;
    private static final Set<String> FORMATS = Set.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx");

    private record Key(String tenant, String digest, String extension, String profile) {}

    private final GotenbergClient converter;
    private final String profile;
    private final Semaphore slots;
    private final Cache<Key, byte[]> cache = CacheBuilder.newBuilder()
            .maximumWeight(64L * 1024 * 1024)
            .weigher((Key key, byte[] pdf) -> Math.max(1024, pdf.length))
            .expireAfterWrite(30, TimeUnit.MINUTES)
            .build();

    public PreviewPdfService(GotenbergClient converter,
                             @Value("${fa.preview.pdf.profile:office-v1}") String profile,
                             @Value("${fa.preview.pdf.concurrency:2}") int concurrency) {
        if (concurrency < 1) throw new IllegalArgumentException("预览转换并发数必须为正数");
        this.converter = converter;
        this.profile = profile;
        this.slots = new Semaphore(concurrency);
    }

    public static boolean supports(String extension) {
        return extension != null && FORMATS.contains(extension);
    }

    public byte[] pdf(String tenant, String extension, byte[] source) {
        if (!supports(extension) || source == null || source.length == 0 || source.length > LIMIT) {
            throw new BuzzException("文件格式或大小不符合预览要求");
        }
        if ("pdf".equals(extension)) {
            if (source.length < 5 || source[0] != '%' || source[1] != 'P' || source[2] != 'D'
                    || source[3] != 'F' || source[4] != '-') throw new BuzzException("无效的 PDF 文件");
            return source;
        }
        Key key = new Key(tenant, DigestUtil.sha256Hex(source), extension, profile);
        try {
            // 相同版本的并发打开共享一次转换，失败的加载不会进入缓存。
            return cache.get(key, () -> {
                if (!slots.tryAcquire()) throw new BuzzException("转换服务繁忙，请稍后重试");
                try {
                    return converter.convert(source, extension, LIMIT, null);
                } finally {
                    slots.release();
                }
            });
        } catch (ExecutionException | UncheckedExecutionException e) {
            if (e.getCause() instanceof BuzzException error) throw error;
            throw new BuzzException("文档转换失败，请稍后重试");
        }
    }
}
