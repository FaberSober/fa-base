package com.faber.api.base.admin.service;

import com.faber.core.exception.BuzzException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.Set;

/** 只提交文件内容，转换地址由后台提供，不接受前端传入的 URL。 */
@Component
public class GotenbergClient {
    private static final Set<String> OFFICE = Set.of("doc", "docx", "ppt", "pptx", "xls", "xlsx");
    private final RestClient client;
    private final String endpoint;

    public GotenbergClient(@Value("${fa.gotenberg.url:${VIEWER_GOTENBERG:}}") String endpoint) {
        this.endpoint = endpoint;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(60000);
        client = RestClient.builder().requestFactory(factory).build();
    }

    public byte[] convert(byte[] bytes, String extension, int limit, String override) {
        if (!OFFICE.contains(extension) || bytes.length == 0 || bytes.length > limit || limit == Integer.MAX_VALUE)
            throw new BuzzException("文件格式或大小不符合转换要求");
        String url = override == null || override.isBlank() ? endpoint : override;
        if (url.isBlank()) throw new BuzzException("未配置文档转换服务，请上传 PDF");
        try {
            var uri = URI.create(url.strip().replaceFirst("/+$", "") + "/forms/libreoffice/convert");
            if (uri.getHost() == null || !Set.of("http", "https").contains(uri.getScheme())
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null)
                throw new BuzzException("文档转换地址无效");
            var form = new LinkedMultiValueMap<String, Object>();
            form.add("files", new ByteArrayResource(bytes) {
                @Override public String getFilename() { return "document." + extension; }
            });
            return client.post().uri(uri).contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form).exchange((request, response) -> {
                        if (!response.getStatusCode().is2xxSuccessful()) throw new BuzzException("文档转换失败");
                        byte[] data = response.getBody().readNBytes(limit + 1);
                        if (data.length > limit) throw new BuzzException("转换后的 PDF 超过大小限制");
                        if (data.length < 5 || data[0] != '%' || data[1] != 'P' || data[2] != 'D'
                                || data[3] != 'F' || data[4] != '-') throw new BuzzException("转换结果不是 PDF");
                        return data;
                    });
        } catch (IllegalArgumentException | RestClientException e) {
            throw new BuzzException("无法连接文档转换服务，请检查配置或稍后重试");
        }
    }
}
