package com.faber.api.base.admin.biz;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.biz.FilePreviewTicketBiz.PreviewGrant;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.api.base.admin.vo.ret.FileReaderRetVo;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.utils.FaRedisUtils;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RMapCache;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class FileReaderBiz {
    private static final String PREFIX = "file-preview:reader:";
    private static final long REVOKE_MARGIN_MS = 30_000;
    private final FileReaderProperties config;
    private final FileReaderClient client;
    private final FaRedisUtils redis;
    private final FileSaveBiz files;

    record Binding(String session, String fileId, String tenant, String user, long expiresAt) {}
    record Active(String id, String session, long expiresAt) {}

    private boolean enabled(PreviewGrant grant) {
        return "viewer".equals(config.getEngine()) && config.getFormats().contains("pdf")
                && client.configured() && config.getTenant().equals(grant.getTenantId())
                && (config.getUsers().isEmpty() || config.getUsers().contains(grant.getUserId()));
    }

    // 普通附件暂只开放本人创建且已明确允许下载的文件。
    private boolean authorized(PreviewGrant grant, FileSave file) {
        return file != null && grant.isDownloadAllowed() && StrUtil.isNotBlank(grant.getUserId())
                && grant.getUserId().equals(file.getCrtUser()) && grant.getFileId().equals(file.getId());
    }

    private boolean supported(FileSave file, String mark) {
        return "pdf".equalsIgnoreCase(file.getExt()) && "application/pdf".equalsIgnoreCase(file.getContentType())
                && FilePreviewTicketBiz.resolveFilename(file).toLowerCase(Locale.ROOT).endsWith(".pdf")
                && file.getSize() != null && file.getSize() > 0 && file.getSize() <= 8L * 1024 * 1024
                && StrUtil.isNotBlank(mark) && mark.matches("[^\\p{Cntrl}]{1,32}");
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
        if (grant == null || !binding.user().equals(grant.getUserId()) || !binding.tenant().equals(grant.getTenantId())
                || !binding.fileId().equals(grant.getFileId()) || !grant.isDownloadAllowed()
                || (StrUtil.isNotBlank(user) && !binding.user().equals(user))
                || (StrUtil.isNotBlank(tenant) && !binding.tenant().equals(tenant))) throw denied();
        return grant;
    }

    private FileSave checkedFile(Binding binding, PreviewGrant grant) {
        FileSave file = files.getById(binding.fileId());
        if (!authorized(grant, file) || !supported(file, grant.getWatermarkText())) throw denied();
        return file;
    }

    public FileReaderRetVo open(String handle, boolean compact, boolean legacy) {
        checkHandle(handle);
        Binding binding = JSON.parseObject(redis.getStr(PREFIX + handle), Binding.class);
        PreviewGrant grant = verify(binding);
        FileSave file = checkedFile(binding, grant);
        if (!enabled(grant)) return new FileReaderRetVo("kk", null, null);
        if (legacy || binding.expiresAt() - System.currentTimeMillis()
                <= REVOKE_MARGIN_MS + config.getTimeoutSeconds() * 1000L) return fallback();
        var gate = redis.getRedisson().<String>getBucket(redis.buildKey(PREFIX + "opening:" + handle));
        if (!gate.setIfAbsent("1", Duration.ofSeconds(config.getTimeoutSeconds() + 5L))) {
            throw new BuzzException("请勿重复申请阅读");
        }
        try {
            FileReaderClient.Created created;
            try {
                created = client.create(grant, FilePreviewTicketBiz.resolveFilename(file), binding.session(), compact);
            } catch (IOException e) {
                checkedFile(binding, verify(binding));
                return fallback();
            }
            String closeHandle = IdUtil.fastSimpleUUID();
            try {
                var active = new Active(created.id(), binding.session(), binding.expiresAt() - REVOKE_MARGIN_MS);
                activeReaders().put(closeHandle, JSON.toJSONString(active), 15, TimeUnit.MINUTES);
                checkedFile(binding, verify(binding));
                return new FileReaderRetVo("viewer", created.entry(), closeHandle);
            } catch (RuntimeException e) {
                client.revoke(created.id());
                throw e;
            }
        } finally {
            gate.expire(Duration.ofSeconds(2));
        }
    }

    private FileReaderRetVo fallback() {
        if (!config.isFallback()) throw new BuzzException("阅读服务暂不可用");
        return new FileReaderRetVo("kk", null, null);
    }

    private RMapCache<String, String> activeReaders() {
        return redis.getRedisson().getMapCache(redis.buildKey(PREFIX + "active:" + config.getTenant() + ":" + config.getEndpoint()));
    }

    public boolean close(String handle) {
        checkHandle(handle);
        var readers = activeReaders();
        String raw = readers.get(handle);
        if (raw == null) return true;
        Active active = JSON.parseObject(raw, Active.class);
        if (!client.revoke(active.id())) {
            // 保留最初的 TTL，服务长期离线时不无限续期。
            if (active.expiresAt() > System.currentTimeMillis()) {
                readers.replace(handle, raw, JSON.toJSONString(new Active(active.id(), active.session(), 0)));
            }
            return false;
        }
        readers.remove(handle);
        return true;
    }

    // 即使切回 kk 也继续回收已发出的会话。保留服务地址与凭证直到清理完成。
    @Scheduled(fixedDelay = 5000)
    public void cleanup() {
        if (!client.configured()) return;
        activeReaders().readAllMap().forEach((handle, raw) -> {
            Active active = JSON.parseObject(raw, Active.class);
            if (active.expiresAt() <= System.currentTimeMillis()
                    || StrUtil.isBlank(redis.getStr(FilePreviewTicketBiz.SESSION_KEY_PREFIX + active.session()))) {
                close(handle);
            }
        });
    }
}
