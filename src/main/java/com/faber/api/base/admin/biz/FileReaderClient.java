package com.faber.api.base.admin.biz;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.core.exception.BuzzException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
class FileReaderClient {
    private final FileReaderProperties config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    record Created(String id, String entry) {}

    private boolean origin(String value) {
        if (StrUtil.isBlank(value)) return false;
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null && value.matches("https?://[^/?#]+");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    boolean managed() {
        return StrUtil.isNotBlank(config.getAppId()) || StrUtil.isNotBlank(config.getAppKey());
    }

    boolean configured() {
        String key = managed() ? config.getAppKey() : config.getKey();
        return origin(config.getEndpoint()) && origin(config.getOrigin())
                && (managed() ? StrUtil.nullToEmpty(config.getAppId()).matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")
                              : StrUtil.isAllNotBlank(config.getTenant(), config.getSource()))
                && key != null && key.getBytes(StandardCharsets.UTF_8).length >= 32
                && key.matches("[!-~]+") && config.getTimeoutSeconds() > 0;
    }

    private HttpRequest.Builder request(String path, int timeout, String tenant) {
        var builder = HttpRequest.newBuilder(URI.create(config.getEndpoint() + "/api/" + path))
                .timeout(Duration.ofSeconds(timeout))
                .header("Authorization", "Bearer " + (managed() ? config.getAppKey() : config.getKey()));
        if (managed()) {
            builder.header("X-Viewer-App", config.getAppId());
            if (StrUtil.isNotBlank(tenant)) builder.header("X-Viewer-Tenant", tenant);
        }
        return builder;
    }

    private Map<String, Long> limits = Map.of();
    private long refreshAt;

    // 能力按应用获取，失败短暂退避。创建时阅读器仍会重新检查权限和文件内容。
    synchronized boolean supports(String ext, long size) {
        if (System.currentTimeMillis() >= refreshAt) {
            limits = Map.of();
            refreshAt = System.currentTimeMillis() + 5000;
            try {
                var response = http.send(request("capabilities", 3, null).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) return false;
                var data = JSON.parseObject(response.body());
                var sizes = data.getJSONObject("maxBytes");
                Map<String, Long> result = new HashMap<>();
                for (String format : data.getJSONArray("formats").toJavaList(String.class)) {
                    result.put(format, sizes.getLongValue(format));
                }
                limits = result;
                refreshAt = System.currentTimeMillis() + 60000;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException ignored) {
                // 无法获取有效的能力清单时不签发阅读器入口。
            }
        }
        return size <= limits.getOrDefault(ext, 0L);
    }

    Created create(FilePreviewTicketBiz.PreviewGrant grant, FileSave file, String session, boolean compact, boolean hideDownload) throws IOException {
        Map<String, String> viewer = new HashMap<>();
        viewer.put("mode", compact ? "compact" : "full");
        if ("xls".equalsIgnoreCase(file.getExt()) || "xlsx".equalsIgnoreCase(file.getExt())) {
            // 交互表格会下发完整工作簿，隐藏下载时使用打印版。
            viewer.put("excelMode", !hideDownload && grant.isDownloadAllowed()
                    && "table".equals(config.getExcelMode()) ? "table" : "pdf");
        }
        String tenant = managed() ? StrUtil.nullToEmpty(grant.getTenantId()) : config.getTenant();
        Map<String, Object> body = new HashMap<>(Map.of("source", managed() ? config.getAppId() : config.getSource(), "tenant", tenant,
                "fileId", grant.getFileId(), "name", FilePreviewTicketBiz.resolveFilename(file),
                "url", config.getOrigin() + FilePreviewTicketBiz.PREVIEW_FILE_PATH + session,
                "permissions", Map.of("allowOriginal", true, "allowDownload", grant.isDownloadAllowed() && !hideDownload),
                "viewer", viewer,
                "watermark", Map.of("enabled", true, "text", grant.getWatermarkText())));
        if (StrUtil.isNotBlank(file.getMd5()) && file.getMd5().matches("[0-9a-fA-F]{32}")) {
            body.put("version", file.getMd5());
        } else {
            // 普通上传首次入库可能仅有创建时间，Viewer 另校验原件内容摘要。
            var revision = file.getUpdTime() != null ? file.getUpdTime() : file.getCrtTime();
            if (revision != null) body.put("version", String.valueOf(revision.getTime()));
        }
        var post = request("previews", config.getTimeoutSeconds(), tenant).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(body))).build();
        try {
            var response = http.send(post, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 415 || status == 429 || status >= 500) throw new IOException("预览服务不可用");
            if (status != 200) throw new BuzzException("预览申请被拒绝");
            JSONObject data;
            try {
                data = JSON.parseObject(response.body());
            } catch (RuntimeException e) {
                throw new BuzzException("预览入口无效");
            }
            if (data == null || !(data.get("id") instanceof String id) || !id.matches("[a-zA-Z0-9_-]{16,128}")
                    || !(data.get("entry") instanceof String entry) || !entry.matches("/view/[a-zA-Z0-9_-]{16,128}")) {
                throw new BuzzException("预览入口无效");
            }
            return new Created(id, entry);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BuzzException("预览申请已取消");
        }
    }

    boolean revoke(String id, String tenant) {
        try {
            var delete = request("previews/" + id, 3, tenant).DELETE().build();
            return http.send(delete, HttpResponse.BodyHandlers.discarding()).statusCode() == 204;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // 由 Redis 中的待撤销记录重试。
        }
        return false;
    }
}
