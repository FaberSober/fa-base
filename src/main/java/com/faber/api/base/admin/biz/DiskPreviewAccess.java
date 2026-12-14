package com.faber.api.base.admin.biz;

/** 由可选网盘模块在当前用户、租户上下文中复核文件库权限及文件版本。 */
public interface DiskPreviewAccess {
    void checkPreviewAccess(Integer storeFileId, String fileId);
}
