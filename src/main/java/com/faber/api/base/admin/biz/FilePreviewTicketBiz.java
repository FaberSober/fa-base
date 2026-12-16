package com.faber.api.base.admin.biz;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.api.base.admin.service.PreviewPdfService;
import com.faber.api.base.admin.service.PreviewArchive;
import com.faber.api.base.admin.vo.ret.FilePreviewResourceRetVo;
import com.faber.api.base.admin.vo.ret.FilePreviewTicketRetVo;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.context.TenantContext;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.BuzzWarnException;
import com.faber.core.utils.FaFileUtils;
import com.faber.core.utils.FaRedisUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * 文件预览短时效凭证。
 *
 * <p>启动 ticket 只允许兑换一次，兑换后生成可被 viewer 多次 Range 请求使用的短时效
 * session。这样既避免长期 Token 出现在 H5 URL，也兼容 PDF/Office renderer 的资源请求方式。</p>
 */
@Slf4j
@Service
public class FilePreviewTicketBiz {

    private static final long TICKET_TTL_SECONDS = 180;
    private static final long SESSION_TTL_SECONDS = 600;
    private static final String TICKET_KEY_PREFIX = "file-preview:ticket:";
    static final String SESSION_KEY_PREFIX = "file-preview:session:";
    static final String PREVIEW_FILE_PATH = "/api/base/admin/fileSave/getPreviewFile/";

    @Resource FaRedisUtils faRedisUtils;
    @Resource FileReaderBiz fileReaderBiz;
    @Resource FileSaveBiz fileSaveBiz;
    @Resource PreviewPdfService previewPdfService;
    @Resource FileReaderProperties readerProperties;

    public FilePreviewTicketRetVo createTicket(String fileId) {
        String normalizedFileId = StrUtil.trim(fileId);
        if (StrUtil.isBlank(normalizedFileId)) {
            throw new BuzzException("文件ID不能为空");
        }

        FileSave fileSave = getFileOrThrow(normalizedFileId);
        PreviewGrant grant = grantFor(fileSave.getId());
        String ticket = IdUtil.fastSimpleUUID();
        faRedisUtils.set(ticketKey(ticket), JSON.toJSONString(grant), TICKET_TTL_SECONDS, TimeUnit.SECONDS);
        return new FilePreviewTicketRetVo(ticket, System.currentTimeMillis() + TICKET_TTL_SECONDS * 1000);
    }

    private PreviewGrant grantFor(String fileId) {
        String userId = BaseContextHandler.getUserId();
        if (StrUtil.isBlank(userId)) {
            throw new BuzzException("请先登录后再预览文件");
        }

        PreviewGrant grant = new PreviewGrant();
        grant.setFileId(fileId);
        grant.setUserId(userId);
        grant.setTenantId(TenantContext.getTenantId());
        grant.setWatermarkText(resolveWatermarkText());
        grant.setDownloadAllowed(true);

        return grant;
    }

    /** 仅供已鉴权业务调用，临时文档与会话同时过期，不创建永久文件或可按 ID 访问的附件。 */
    public FilePreviewResourceRetVo previewWord(String filename, byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 8 * 1024 * 1024) {
            throw new BuzzException("文档为空或超过 8 MB，请下载原件");
        }
        PreviewGrant grant = grantFor(IdUtil.fastSimpleUUID());
        grant.setWordName(filename);
        grant.setWordSize((long) bytes.length);
        FilePreviewResourceRetVo resource = createResource(grant, grant.wordFile(), ReaderMode.COMPATIBLE);
        if (resource.getReaderHandle() == null && resource.getPdfSession() == null) throw new BuzzException("阅读服务未配置或当前用户无权预览");
        faRedisUtils.set(wordKey(grant), Base64.getEncoder().encodeToString(bytes), SESSION_TTL_SECONDS, TimeUnit.SECONDS);
        return resource;
    }

    private static String wordKey(PreviewGrant grant) {
        return "file-preview:word:" + grant.getFileId();
    }

    public FilePreviewResourceRetVo exchangeTicket(String ticket) {
        return exchangeTicket(ticket, false);
    }

    public FilePreviewResourceRetVo exchangeTicket(String ticket, boolean offerReader) {
        return exchangeTicket(ticket, offerReader ? ReaderMode.COMPATIBLE : ReaderMode.NONE, null);
    }

    private enum ReaderMode { NONE, COMPATIBLE, EMBEDDED_FIRST, LOCAL, STANDALONE }

    private ReaderMode explicitMode(String mode) {
        return switch (mode) {
            case "local" -> ReaderMode.LOCAL;
            case "standalone" -> ReaderMode.STANDALONE;
            default -> throw new BuzzException("预览模式无效");
        };
    }

    public FilePreviewResourceRetVo previewSample(String key, String mode) {
        PreviewGrant grant = grantFor(IdUtil.fastSimpleUUID());
        grant.setSampleKey(key);
        return createResource(grant, PreviewSamples.file(grant), explicitMode(mode));
    }

    public FilePreviewResourceRetVo exchangeModeTicket(String ticket, String mode) {
        return exchangeTicket(ticket, explicitMode(mode), null);
    }

    public FilePreviewResourceRetVo exchangeEmbeddedTicket(String ticket) {
        return exchangeTicket(ticket, ReaderMode.EMBEDDED_FIRST, null);
    }

    public FilePreviewResourceRetVo exchangeDiskPreview(String ticket, Integer storeFileId) {
        return exchangeDiskPreview(ticket, storeFileId, null);
    }

    public FilePreviewResourceRetVo exchangeDiskPreview(String ticket, Integer storeFileId, String mode) {
        if (storeFileId == null) throw new BuzzException("缺少网盘文件编号");
        ReaderMode selected = mode == null || "embedded".equals(mode) ? ReaderMode.EMBEDDED_FIRST : explicitMode(mode);
        return exchangeTicket(ticket, selected, storeFileId);
    }

    private FilePreviewResourceRetVo exchangeTicket(String ticket, ReaderMode mode, Integer storeFileId) {
        String normalizedTicket = StrUtil.trim(ticket);
        if (StrUtil.isBlank(normalizedTicket)) {
            throw new BuzzException("预览凭证不能为空");
        }

        String rawGrant = faRedisUtils.getRedisson()
                .<String>getBucket(faRedisUtils.buildKey(ticketKey(normalizedTicket)))
                .getAndDelete();
        if (StrUtil.isBlank(rawGrant)) {
            throw new BuzzException("预览凭证无效或已过期");
        }

        PreviewGrant grant;
        try {
            grant = JSON.parseObject(rawGrant, PreviewGrant.class);
        } catch (Exception e) {
            log.warn("文件预览凭证内容无法解析");
            throw new BuzzException("预览凭证无效或已过期");
        }

        if (storeFileId != null) {
            grant.setStoreFileId(storeFileId);
            fileReaderBiz.checkDiskAccess(grant);
        }
        return createResource(grant, getFileOrThrow(grant.getFileId()), mode);
    }

    private FilePreviewResourceRetVo createResource(PreviewGrant grant, FileSave fileSave, ReaderMode mode) {
        String session = IdUtil.fastSimpleUUID();
        long expiresAt = System.currentTimeMillis() + SESSION_TTL_SECONDS * 1000;
        String ext = StrUtil.nullToEmpty(fileSave.getExt()).toLowerCase(Locale.ROOT);
        boolean allowed = mode != ReaderMode.NONE && mode != ReaderMode.STANDALONE && canPreview(grant, fileSave);
        grant.setPdfEnabled(allowed && PreviewPdfService.supports(ext));
        boolean interactive = PreviewArchive.sheet(ext) && (!PreviewPdfService.supports(ext)
                || "table".equals(readerProperties.getExcelMode()));
        grant.setEmbeddedExt(allowed && ("zip".equals(ext) || interactive) ? ext : null);
        faRedisUtils.set(sessionKey(session), JSON.toJSONString(grant), SESSION_TTL_SECONDS, TimeUnit.SECONDS);

        FilePreviewResourceRetVo result = new FilePreviewResourceRetVo();
        result.setFileId(fileSave.getId());
        result.setFilename(resolveFilename(fileSave));
        result.setContentType(fileSave.getContentType());
        result.setExt(fileSave.getExt());
        result.setSize(fileSave.getSize());
        result.setPreviewUrl(PREVIEW_FILE_PATH + session);
        if (grant.isPdfEnabled()) result.setPdfSession(session);
        if (grant.getEmbeddedExt() != null) result.setEmbeddedSession(session);
        result.setThumbnailUrl("/api/base/admin/fileSave/getPreviewThumbnail/" + session);
        result.setExpiresAt(expiresAt);
        // 新管理端已有内嵌入口时无需探测独立服务。旧客户端仍可获取 readerHandle。
        if (mode == ReaderMode.STANDALONE) result.setReaderConfigured(readerProperties.configured());
        if (mode == ReaderMode.STANDALONE || mode == ReaderMode.COMPATIBLE || (mode == ReaderMode.EMBEDDED_FIRST
                && !grant.isPdfEnabled() && grant.getEmbeddedExt() == null)) {
            result.setReaderHandle(fileReaderBiz.offer(session, grant, fileSave, expiresAt));
        }
        result.setDownloadUrl("/api/base/admin/fileSave/getPreviewDownload/" + session);
        result.setDownloadAllowed(grant.isDownloadAllowed());
        result.setWatermarkText(grant.getWatermarkText());
        return result;
    }

    private boolean canPreview(PreviewGrant grant, FileSave file) {
        String ext = StrUtil.nullToEmpty(file.getExt()).toLowerCase(Locale.ROOT);
        return grant.isDownloadAllowed()
                && StrUtil.isNotBlank(grant.getUserId()) && Objects.equals(grant.getFileId(), file.getId())
                && (grant.getStoreFileId() != null || grant.getUserId().equals(file.getCrtUser()))
                && (readerProperties.getUsers().isEmpty() || readerProperties.getUsers().contains(grant.getUserId()))
                && (readerProperties.getFormats() == null || readerProperties.getFormats().contains(ext))
                && resolveFilename(file).toLowerCase(Locale.ROOT).endsWith("." + ext)
                && file.getSize() != null && file.getSize() > 0 && file.getSize() <= PreviewPdfService.LIMIT;
    }

    /** 每次访问（包括缓存命中）均要求登录人与票据身份一致，并重查网盘授权。 */
    public byte[] previewPdf(String session) throws IOException {
        PreviewGrant grant = authorizedGrant(session);
        if (!grant.isPdfEnabled()) throw new BuzzException("未授权 PDF 预览");
        FileSave file = grant.resolveFile(this::getFileOrThrow);
        byte[] pdf = previewPdfService.pdf(grant.getTenantId(), file.getExt().toLowerCase(Locale.ROOT), readSource(grant, file));
        recheck(session, grant);
        return pdf;
    }

    public PreviewArchive.Index previewArchive(String session) throws IOException {
        PreviewGrant grant = authorizedGrant(session);
        var index = PreviewArchive.index(embeddedSource(grant, true));
        recheck(session, grant);
        return index;
    }

    public byte[] previewMember(String session, String revision, int index) throws IOException {
        PreviewGrant grant = authorizedGrant(session);
        var member = PreviewArchive.member(embeddedSource(grant, true), revision, index);
        String ext = member.extension();
        byte[] data = member.bytes();
        if (PreviewArchive.sheet(ext)) PreviewArchive.checkSheet(ext, data);
        else if (PreviewPdfService.supports(ext)) data = previewPdfService.pdf(grant.getTenantId(), ext, data);
        recheck(session, grant);
        return data;
    }

    public byte[] previewSheet(String session) throws IOException {
        PreviewGrant grant = authorizedGrant(session);
        byte[] data = embeddedSource(grant, false);
        PreviewArchive.checkSheet(grant.getEmbeddedExt(), data);
        recheck(session, grant);
        return data;
    }

    private byte[] embeddedSource(PreviewGrant grant, boolean archive) throws IOException {
        String ext = grant.getEmbeddedExt();
        if (ext == null || (archive ? !"zip".equals(ext) : !PreviewArchive.sheet(ext))) {
            throw new BuzzException("未授权该预览格式");
        }
        FileSave file = grant.resolveFile(this::getFileOrThrow);
        if (!ext.equalsIgnoreCase(file.getExt())) throw new BuzzException("文件格式已变化");
        return readSource(grant, file);
    }

    private byte[] readSource(PreviewGrant grant, FileSave file) throws IOException {
        if (!canPreview(grant, file)) throw new BuzzException("当前文件不支持预览或无权访问");
        byte[] source;
        if (grant.getSampleKey() != null) {
            try (var input = PreviewSamples.resource(grant.getSampleKey()).getInputStream()) {
                source = input.readNBytes(PreviewPdfService.LIMIT + 1);
            }
        } else if (grant.getWordName() != null) {
            String encoded = faRedisUtils.getStr(wordKey(grant));
            if (StrUtil.isBlank(encoded)) throw new BuzzException("临时文档已过期");
            source = Base64.getDecoder().decode(encoded);
        } else {
            File local = fileSaveBiz.getFileObj(file);
            try (var input = Files.newInputStream(local.toPath())) {
                source = input.readNBytes(PreviewPdfService.LIMIT + 1);
            } finally {
                if (!isLocalFile(file)) FileUtil.del(local);
            }
        }
        if (source.length != file.getSize()) throw new BuzzException("文件大小已变化，请重新打开");
        return source;
    }

    private void recheck(String session, PreviewGrant grant) {
        if (!grant.equals(authorizedGrant(session))) throw new BuzzException("文件预览会话已变更");
    }

    private PreviewGrant authorizedGrant(String session) {
        PreviewGrant grant = sessionGrant(session, true);
        String user = BaseContextHandler.getUserId();
        if (StrUtil.isBlank(user)
                || !user.equals(grant.getUserId()) || StrUtil.isBlank(grant.getFileId())
                || !Objects.equals(TenantContext.getTenantId(), grant.getTenantId())
                || (!readerProperties.getUsers().isEmpty() && !readerProperties.getUsers().contains(user))) {
            throw new BuzzException("无权访问当前预览文件");
        }
        return grant;
    }

    public void downloadBySession(String session) throws IOException {
        streamBySession(session, false);
    }

    public void downloadFileBySession(String session) throws IOException {
        streamBySession(session, true);
    }

    public void thumbnailBySession(String session) throws IOException {
        PreviewGrant grant = sessionGrant(session, false);
        if (grant.getSampleKey() != null || grant.getWordName() != null) throw new BuzzException("临时文档不支持缩略图");
        FileSave file = getFileOrThrow(grant.getFileId());
        HttpServletResponse response = ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes()).getResponse();
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        fileSaveBiz.getFilePreview(file.getId());
    }

    private PreviewGrant sessionGrant(String session, boolean requireDownloadPermission) {
        String normalizedSession = StrUtil.trim(session);
        if (StrUtil.isBlank(normalizedSession)) {
            throw new BuzzException("预览会话不能为空");
        }

        String rawGrant = faRedisUtils.getStr(sessionKey(normalizedSession));
        if (StrUtil.isBlank(rawGrant)) {
            throw new BuzzException("预览会话无效或已过期");
        }

        PreviewGrant grant;
        try {
            grant = JSON.parseObject(rawGrant, PreviewGrant.class);
        } catch (Exception e) {
            log.warn("文件预览会话内容无法解析");
            throw new BuzzException("预览会话无效或已过期");
        }

        if (grant == null) throw new BuzzException("预览会话无效或已过期");
        if (requireDownloadPermission && !grant.isDownloadAllowed()) {
            throw new BuzzException("当前文件不允许下载");
        }

        if (grant.getStoreFileId() != null) fileReaderBiz.checkDiskAccess(grant);
        return grant;
    }

    private void streamBySession(String session, boolean requireDownloadPermission) throws IOException {
        PreviewGrant grant = sessionGrant(session, requireDownloadPermission);
        if (grant.getSampleKey() != null) {
            FileSave file = PreviewSamples.file(grant);
            HttpServletResponse response = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getResponse();
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType(file.getContentType());
            response.setContentLengthLong(file.getSize());
            try (var input = PreviewSamples.resource(grant.getSampleKey()).getInputStream()) {
                input.transferTo(response.getOutputStream());
            }
            return;
        }
        if (grant.getWordName() != null) {
            String encoded = faRedisUtils.getStr(wordKey(grant));
            if (StrUtil.isBlank(encoded)) throw new BuzzException("临时文档已过期");
            HttpServletResponse response = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getResponse();
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setContentType(grant.wordFile().getContentType());
            response.setContentLengthLong(grant.getWordSize());
            response.getOutputStream().write(Base64.getDecoder().decode(encoded));
            return;
        }
        FileSave fileSave = getFileOrThrow(grant.getFileId());
        File file = fileSaveBiz.getFileObj(fileSave);
        boolean temporaryFile = !isLocalFile(fileSave);
        try {
            HttpServletResponse response = ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes()).getResponse();
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
            FaFileUtils.downloadFileShard(file, resolveFilename(fileSave));
        } finally {
            if (temporaryFile) {
                FileUtil.del(file);
            }
        }
    }

    private FileSave getFileOrThrow(String fileId) {
        FileSave fileSave = fileSaveBiz.getById(fileId);
        if (fileSave == null) {
            throw new BuzzWarnException("文件不存在或已删除");
        }
        return fileSave;
    }

    private String resolveWatermarkText() {
        String name = BaseContextHandler.getName();
        String username = BaseContextHandler.getUsername();
        if (StrUtil.isNotBlank(name) && StrUtil.isNotBlank(username)) {
            return name + "/" + username;
        }
        return StrUtil.blankToDefault(name, username);
    }

    static String resolveFilename(FileSave fileSave) {
        if (StrUtil.isNotBlank(fileSave.getOriginalFilename())) {
            return fileSave.getOriginalFilename();
        }
        if (StrUtil.isNotBlank(fileSave.getFilename())) {
            return fileSave.getFilename();
        }
        return fileSave.getId();
    }

    private boolean isLocalFile(FileSave fileSave) {
        return StrUtil.startWith(fileSave.getPlatform(), "local-");
    }

    private String ticketKey(String ticket) {
        return TICKET_KEY_PREFIX + ticket;
    }

    private String sessionKey(String session) {
        return SESSION_KEY_PREFIX + session;
    }

    @Data
    public static class PreviewGrant {
        private String fileId;
        private Integer storeFileId;
        private String userId;
        private String tenantId;
        private String watermarkText;
        private boolean downloadAllowed;
        private boolean pdfEnabled;
        private String embeddedExt;
        private String wordName;
        private Long wordSize;
        private String sampleKey;

        FileSave resolveFile(java.util.function.Function<String, FileSave> lookup) {
            if (sampleKey != null) return PreviewSamples.file(this);
            return wordName == null ? lookup.apply(fileId) : wordFile();
        }

        FileSave wordFile() {
            FileSave file = new FileSave();
            file.setId(fileId);
            file.setCrtUser(userId);
            file.setOriginalFilename(wordName);
            file.setExt("docx");
            file.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            file.setSize(wordSize);
            return file;
        }
    }
}
