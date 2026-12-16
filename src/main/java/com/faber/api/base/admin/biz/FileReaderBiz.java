package com.faber.api.base.admin.biz;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.biz.FilePreviewTicketBiz.PreviewGrant;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.api.base.admin.vo.ret.FileReaderRetVo;
import com.faber.core.constant.FaSetting;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RMapCache;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class FileReaderBiz {
    private static final Map<String, String> MIME_TYPES = Map.of(
            "pdf", "application/pdf",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xls", "application/vnd.ms-excel",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "ppt", "application/vnd.ms-powerpoint",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final String PREFIX = "file-preview:reader:";
    private static final long REVOKE_MARGIN_MS = 30_000;
    private final FileReaderProperties config;
    private final FaSetting faSetting;
    private final FileReaderClient client;
    private final FaRedisUtils redis;
    private final FileSaveBiz files;
    private final ObjectProvider<DiskPreviewAccess> diskAccess;

    record Binding(String session, String fileId, String tenant, String user, long expiresAt) {}
    record Active(String id, String session, long expiresAt, String tenant) {}

    private boolean enabled(PreviewGrant grant) {
        // 单租户应用没有业务租户上下文，阅读器租户仅用于服务间请求。
        boolean matches = faSetting.isTenantEnabled()
                ? StrUtil.isNotBlank(grant.getTenantId()) && (client.managed()
                    ? grant.getTenantId().matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")
                    : grant.getTenantId().equals(config.getTenant()))
                : StrUtil.isBlank(grant.getTenantId());
        return matches && client.configured()
                && (config.getUsers().isEmpty() || config.getUsers().contains(grant.getUserId()));
    }

    // 取流和定时清理没有登录上下文，仅在权限查询期间使用服务端保存的身份。
    void checkDiskAccess(PreviewGrant grant) {
        if (grant.getStoreFileId() == null) return;
        String user = BaseContextHandler.getUserId();
        String tenant = TenantContext.getTenantId();
        DiskPreviewAccess access = diskAccess.getIfAvailable();
        if (access == null || StrUtil.isBlank(grant.getUserId())
                || (StrUtil.isNotBlank(user) && !user.equals(grant.getUserId()))
                || (StrUtil.isNotBlank(tenant) && !tenant.equals(grant.getTenantId()))) throw denied();
        try {
            BaseContextHandler.setUserId(grant.getUserId());
            TenantContext.setTenantId(grant.getTenantId());
            access.checkPreviewAccess(grant.getStoreFileId(), grant.getFileId());
        } finally {
            TenantContext.setTenantId(tenant);
            BaseContextHandler.setUserId(user);
        }
    }

    // 普通附件暂只开放本人创建且已明确允许下载的文件。
    private boolean authorized(PreviewGrant grant, FileSave file) {
        return file != null && grant.isDownloadAllowed() && StrUtil.isNotBlank(grant.getUserId())
                && grant.getFileId().equals(file.getId())
                && (grant.getStoreFileId() != null || grant.getUserId().equals(file.getCrtUser()));
    }

    private boolean supported(FileSave file, String mark) {
        String ext = StrUtil.nullToEmpty(file.getExt()).toLowerCase(Locale.ROOT);
        if (ext.isEmpty() || config.getFormats() != null && !config.getFormats().contains(ext)
                || !FilePreviewTicketBiz.resolveFilename(file).toLowerCase(Locale.ROOT).endsWith("." + ext)
                || file.getSize() == null || file.getSize() <= 0
                || StrUtil.isBlank(mark) || !mark.matches("[^\\p{Cntrl}]{1,32}")) return false;
        if (client.managed()) return client.supports(ext, file.getSize());
        String mime = MIME_TYPES.get(ext);
        // 部分存储只记录二进制流，Office 文件内容仍由 Viewer 取件后校验。
        boolean binaryOffice = !"pdf".equals(ext) && "application/octet-stream".equalsIgnoreCase(file.getContentType());
        return mime != null && (mime.equalsIgnoreCase(file.getContentType()) || binaryOffice)
                && file.getSize() <= 8L * 1024 * 1024;
    }

    String offer(String session, PreviewGrant grant, FileSave file, long expiresAt) {
        if (!enabled(grant) || !authorized(grant, file) || !supported(file, grant.getWatermarkText())) return null;
        String handle = IdUtil.fastSimpleUUID();
        var binding = new Binding(session, file.getId(), grant.getTenantId(), grant.getUserId(), expiresAt);
        redis.set(PREFIX + handle, JSON.toJSONString(binding), Math.max(1, expiresAt - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
        return handle;
    }

    private void checkHandle(String handle) {
        if (handle == null || !handle.matches("[a-f0-9]{32}")) throw denied();
    }

    private BuzzException denied() {
        return new BuzzException("阅读授权无效或已过期，请重新打开文件");
    }

    private PreviewGrant verify(Binding binding) {
        if (binding == null || binding.expiresAt() <= System.currentTimeMillis()) throw denied();
        String user = BaseContextHandler.getUserId();
        String tenant = TenantContext.getTenantId();
        PreviewGrant grant = JSON.parseObject(redis.getStr(FilePreviewTicketBiz.SESSION_KEY_PREFIX + binding.session()), PreviewGrant.class);
        if (grant == null || !binding.user().equals(grant.getUserId()) || !Objects.equals(binding.tenant(), grant.getTenantId())
                || !binding.fileId().equals(grant.getFileId()) || !grant.isDownloadAllowed()
                || (StrUtil.isNotBlank(user) && !binding.user().equals(user))
                || (StrUtil.isNotBlank(tenant) && !tenant.equals(binding.tenant()))) throw denied();
        checkDiskAccess(grant);
        return grant;
    }

    private FileSave checkedFile(Binding binding, PreviewGrant grant) {
        FileSave file = grant.getWordName() == null ? files.getById(binding.fileId()) : grant.wordFile();
        if (!authorized(grant, file) || !supported(file, grant.getWatermarkText())) throw denied();
        return file;
    }

    public FileReaderRetVo open(String handle, boolean compact, boolean hideDownload) {
        checkHandle(handle);
        Binding binding = JSON.parseObject(redis.getStr(PREFIX + handle), Binding.class);
        PreviewGrant grant = verify(binding);
        FileSave file = checkedFile(binding, grant);
        if (!enabled(grant)) throw denied();
        if (binding.expiresAt() - System.currentTimeMillis()
                <= REVOKE_MARGIN_MS + config.getTimeoutSeconds() * 1000L) throw denied();
        var gate = redis.getRedisson().<String>getBucket(redis.buildKey(PREFIX + "opening:" + handle));
        if (!gate.setIfAbsent("1", Duration.ofSeconds(config.getTimeoutSeconds() + 5L))) {
            throw new BuzzException("请勿重复申请阅读");
        }
        try {
            FileReaderClient.Created created;
            try {
                created = client.create(grant, file, binding.session(), compact, hideDownload);
            } catch (IOException e) {
                checkedFile(binding, verify(binding));
                throw new BuzzException("阅读服务暂不可用，请稍后重试");
            }
            String closeHandle = IdUtil.fastSimpleUUID();
            try {
                var active = new Active(created.id(), binding.session(), binding.expiresAt() - REVOKE_MARGIN_MS, binding.tenant());
                activeReaders().put(closeHandle, JSON.toJSONString(active), 15, TimeUnit.MINUTES);
                checkedFile(binding, verify(binding));
                return new FileReaderRetVo("viewer", created.entry(), closeHandle);
            } catch (RuntimeException e) {
                client.revoke(created.id(), binding.tenant());
                throw e;
            }
        } finally {
            gate.expire(Duration.ofSeconds(2));
        }
    }

    private RMapCache<String, String> activeReaders() {
        return redis.getRedisson().getMapCache(redis.buildKey(PREFIX + "active:" + (client.managed() ? "app:" + config.getAppId() : config.getTenant()) + ":" + config.getEndpoint()));
    }

    public boolean close(String handle) {
        checkHandle(handle);
        var readers = activeReaders();
        String raw = readers.get(handle);
        if (raw == null) return true;
        Active active = JSON.parseObject(raw, Active.class);
        if (!client.revoke(active.id(), active.tenant())) {
            // 保留最初的 TTL，服务长期离线时不无限续期。
            if (active.expiresAt() > System.currentTimeMillis()) {
                readers.replace(handle, raw, JSON.toJSONString(new Active(active.id(), active.session(), 0, active.tenant())));
            }
            return false;
        }
        readers.remove(handle);
        return true;
    }

    private boolean sessionValid(String session) {
        try {
            PreviewGrant grant = JSON.parseObject(redis.getStr(FilePreviewTicketBiz.SESSION_KEY_PREFIX + session), PreviewGrant.class);
            if (grant == null) return false;
            checkDiskAccess(grant);
            return true;
        } catch (RuntimeException unavailable) {
            // 无法确认授权时终止该会话，继续检查其他阅读器。
            return false;
        }
    }

    // 回收已发出的会话。保留服务地址与凭证直到清理完成。
    @Scheduled(fixedDelay = 5000)
    public void cleanup() {
        if (!client.configured()) return;
        activeReaders().readAllMap().forEach((handle, raw) -> {
            Active active = JSON.parseObject(raw, Active.class);
            if (active.expiresAt() <= System.currentTimeMillis()
                    || !sessionValid(active.session())) {
                close(handle);
            }
        });
    }
}
