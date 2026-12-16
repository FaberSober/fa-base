package com.faber.api.base.admin.vo.ret;

import lombok.Data;

/**
 * 文件预览 session 资源信息。
 */
@Data
public class FilePreviewResourceRetVo {

    private String fileId;
    private String filename;
    private String contentType;
    private String ext;
    private Long size;
    private String previewUrl;
    /** 通过 X-Preview-Session 提交至鉴权 PDF 接口。 */
    private String pdfSession;
    private String embeddedSession;
    private String readerHandle;
    private Boolean readerConfigured;
    private String thumbnailUrl;
    private Long expiresAt;
    private String downloadUrl;
    private boolean downloadAllowed;
    private String watermarkText;
}
