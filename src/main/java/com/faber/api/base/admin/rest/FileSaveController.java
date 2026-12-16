package com.faber.api.base.admin.rest;

import cn.hutool.core.map.MapUtil;
import jakarta.annotation.Resource;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.faber.core.annotation.FaFileAccess;
import com.faber.api.base.admin.biz.FileSaveBiz;
import com.faber.api.base.admin.service.PreviewArchive;
import com.faber.api.base.admin.biz.FileReaderBiz;
import com.faber.api.base.admin.vo.ret.FileReaderRetVo;
import com.faber.core.annotation.FaNoLog;
import com.faber.api.base.icon.IconImage;
import com.faber.api.base.admin.biz.FilePreviewTicketBiz;
import com.faber.api.base.admin.entity.FileSave;
import com.faber.api.base.admin.vo.req.FilePreviewExchangeReqVo;
import com.faber.api.base.admin.vo.req.FilePreviewTicketReqVo;
import com.faber.api.base.admin.vo.ret.FilePreviewResourceRetVo;
import com.faber.api.base.admin.vo.ret.FilePreviewTicketRetVo;
import com.faber.api.base.telemetry.annotation.StatEvent;
import com.faber.core.annotation.FaLogBiz;
import com.faber.core.annotation.FaLogOpr;
import com.faber.core.annotation.LogNoRet;
import com.faber.core.config.annotation.ApiToken;
import com.faber.core.config.annotation.IgnoreUserToken;
import com.faber.core.enums.LogCrudEnum;
import com.faber.core.service.ConfigSysService;
import com.faber.core.utils.FaFileUploadUtils;
import com.faber.core.vo.config.FaConfig;
import com.faber.core.vo.msg.Ret;
import com.faber.core.web.rest.BaseController;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

import jakarta.validation.Valid;

@FaLogBiz("文件")
@Controller
@RequestMapping("/api/base/admin/fileSave")
public class FileSaveController extends BaseController<FileSaveBiz, FileSave, String> {

    @Resource FileReaderBiz fileReaderBiz;
    @Resource ConfigSysService configSysService;
    @Resource FilePreviewTicketBiz filePreviewTicketBiz;

    @FaLogOpr("创建文件预览凭证")
    @PostMapping("/createPreviewTicket")
    @ResponseBody
    @LogNoRet
    public Ret<FilePreviewTicketRetVo> createPreviewTicket(@Valid @RequestBody FilePreviewTicketReqVo reqVo) {
        return ok(filePreviewTicketBiz.createTicket(reqVo.getFileId()));
    }

    @FaLogOpr("兑换文件预览会话")
    @PostMapping("/exchangePreviewTicket")
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public Ret<FilePreviewResourceRetVo> exchangePreviewTicket(@Valid @RequestBody FilePreviewExchangeReqVo reqVo,
            @RequestHeader(value = "X-Preview-Mode", required = false) String mode) {
        if ("local".equals(mode) || "standalone".equals(mode)) {
            return ok(filePreviewTicketBiz.exchangeModeTicket(reqVo.getTicket(), mode));
        }
        if ("embedded".equals(mode)) return ok(filePreviewTicketBiz.exchangeEmbeddedTicket(reqVo.getTicket()));
        return ok(filePreviewTicketBiz.exchangeTicket(reqVo.getTicket(), true));
    }

    @PostMapping("/previewSample")
    @ResponseBody
    @FaNoLog
    @LogNoRet
    public Ret<FilePreviewResourceRetVo> previewSample(@RequestParam("key") String key,
            @RequestHeader("X-Preview-Mode") String mode) {
        return ok(filePreviewTicketBiz.previewSample(key, mode));
    }

    @PostMapping("/openReader")
    @ResponseBody
    @IgnoreUserToken
    @FaNoLog
    @LogNoRet
    public Ret<FileReaderRetVo> openReader(@RequestHeader("X-Reader-Handle") String handle,
                                           @RequestParam(defaultValue = "false") boolean compact,
                                           @RequestParam(defaultValue = "false") boolean hideDownload) {
        return ok(fileReaderBiz.open(handle, compact, hideDownload));
    }

    @PostMapping("/closeReader")
    @ResponseBody
    @IgnoreUserToken
    @FaNoLog
    @LogNoRet
    public Ret<Boolean> closeReader(@RequestHeader("X-Reader-Handle") String handle) {
        return ok(fileReaderBiz.close(handle));
    }

    @GetMapping("/getPreviewArchive")
    @ResponseBody
    @FaNoLog
    @LogNoRet
    public Ret<PreviewArchive.Index> getPreviewArchive(@RequestHeader("X-Preview-Session") String session) throws IOException {
        return ok(filePreviewTicketBiz.previewArchive(session));
    }

    @GetMapping("/getPreviewMember")
    @ResponseBody
    @FaNoLog
    @LogNoRet
    public ResponseEntity<byte[]> getPreviewMember(@RequestHeader("X-Preview-Session") String session,
            @RequestParam("revision") String revision, @RequestParam("index") int index) throws IOException {
        return previewBytes(filePreviewTicketBiz.previewMember(session, revision, index));
    }

    @GetMapping("/getPreviewSheet")
    @ResponseBody
    @FaNoLog
    @LogNoRet
    public ResponseEntity<byte[]> getPreviewSheet(@RequestHeader("X-Preview-Session") String session) throws IOException {
        return previewBytes(filePreviewTicketBiz.previewSheet(session));
    }

    private ResponseEntity<byte[]> previewBytes(byte[] data) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Cache-Control", "private, no-store")
                .header("Referrer-Policy", "no-referrer")
                .header("X-Content-Type-Options", "nosniff")
                .body(data);
    }

    @GetMapping("/getPreviewPdf")
    @ResponseBody
    @FaNoLog
    @LogNoRet
    public ResponseEntity<byte[]> getPreviewPdf(@RequestHeader("X-Preview-Session") String session) throws IOException {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header("Cache-Control", "private, no-store")
                .header("Referrer-Policy", "no-referrer")
                .header("X-Content-Type-Options", "nosniff")
                .body(filePreviewTicketBiz.previewPdf(session));
    }

    @FaLogOpr("文件预览流")
    @GetMapping("/getPreviewFile/{session}")
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public void getPreviewFile(@PathVariable("session") String session) throws IOException {
        filePreviewTicketBiz.downloadBySession(session);
    }

    @FaLogOpr("文件预览缩略图")
    @GetMapping("/getPreviewThumbnail/{session}")
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public void getPreviewThumbnail(@PathVariable("session") String session) throws IOException {
        filePreviewTicketBiz.thumbnailBySession(session);
    }

    @FaLogOpr("文件预览下载")
    @GetMapping("/getPreviewDownload/{session}")
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public void getPreviewDownload(@PathVariable("session") String session) throws IOException {
        filePreviewTicketBiz.downloadFileBySession(session);
    }

    @PostMapping("/uploadIcon")
    @ResponseBody
    public Ret<FileSave> uploadIcon(@RequestParam("file") MultipartFile file) throws IOException {
        IconImage.validate(file.getOriginalFilename(), file.getSize(), file.getInputStream());
        return ok(baseBiz.upload(file));
    }

    @FaLogOpr(value = "上传文件", crud = LogCrudEnum.C)
    @StatEvent(value = "file.upload", module = "file", bizType = "file")
    @PostMapping("/upload")
    @ResponseBody
    public Ret<FileSave> upload(@RequestParam("file") MultipartFile file) throws IOException {
        FileSave data = baseBiz.upload(file);
        return ok(data);
    }

    @FaLogOpr(value = "URL上传文件", crud = LogCrudEnum.C)
    @StatEvent(value = "file.upload", module = "file", bizType = "file")
    @PostMapping("/uploadFromUrl")
    @ResponseBody
    public Ret<FileSave> uploadFromUrl(@RequestBody Map<String, Object> params) {
        String url = MapUtil.getStr(params, "url");
        FileSave data = baseBiz.uploadFromUrl(url);
        return ok(data);
    }

    @FaLogOpr(value = "同步七牛云URL信息", crud = LogCrudEnum.C)
    @PostMapping("/syncUrlQiniu")
    @ResponseBody
    public Ret<FileSave> syncUrlQiniu(@RequestBody Map<String, Object> params) {
        String url = MapUtil.getStr(params, "url");
        FileSave data = baseBiz.syncUrlQiniu(url);
        return ok(data);
    }

    @FaLogOpr("文件分片获取")
    @GetMapping("/getFile/{fileId}")
    @FaFileAccess(allowPublicResource = true)
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public void getFile(@PathVariable("fileId") String fileId) throws IOException {
        baseBiz.downloadFileById(fileId);
    }

    @FaLogOpr("图片缩略图")
    @GetMapping("/getFilePreview/{fileId}")
    @FaFileAccess(allowPublicResource = true)
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public void getFilePreview(@PathVariable("fileId") String fileId) throws IOException {
        baseBiz.getFilePreview(fileId);
    }

    @FaLogOpr("文件字符获取")
    @GetMapping("/getFileStr/{fileId}")
    @FaFileAccess
    @ResponseBody
    @IgnoreUserToken
    @LogNoRet
    public Ret<String> getFileStr(@PathVariable("fileId") String fileId) {
        String data = baseBiz.getFileStr(fileId);
        return ok(data);
    }

   @FaLogOpr("七牛云token")
   @GetMapping("/getQiniuUploadToken")
   @ResponseBody
   @LogNoRet
   public Ret<JSONObject> getQiniuUploadToken() {
        FaConfig faConfig = configSysService.getConfig();
        String token = FaFileUploadUtils.getQiniuUploadToken(faConfig.getQiniuAk(), faConfig.getQiniuSk(), faConfig.getQiniuBucketName());

        JSONObject data = new JSONObject();
        data.put("token", token);
        data.put("domain", faConfig.getQiniuDomain());
        data.put("bucketName", faConfig.getQiniuBucketName());
        data.put("basePath", faConfig.getQiniuBasePath());
        data.put("accessType", faConfig.getQiniuAccessType().getValue());
        return ok(data);
    }

    @GetMapping("/getWorkerId")
    @ResponseBody
    public Ret<String> getWorkerId() {
        String id = IdWorker.getId() + "";
        return ok(id);
    }

    @FaLogOpr(value = "上传文件-通过api上传", crud = LogCrudEnum.C)
    @PostMapping("/uploadByApi")
    @ApiToken
    @ResponseBody
    public Ret<FileSave> uploadByApi(@RequestParam("file") MultipartFile file) throws IOException {
        FileSave data = baseBiz.upload(file);
        return ok(data);
    }
}
