package com.faber.api.base.admin.vo.ret;

/** 仅向浏览器提供阅读入口和关闭句柄。 */
public record FileReaderRetVo(String engine, String entry, String closeHandle) {
}
