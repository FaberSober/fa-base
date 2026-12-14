package com.faber.api.base.admin.vo.ret;

/** kk 使用原资源，viewer 只暴露一次性相对入口和关闭句柄。 */
public record FileReaderRetVo(String engine, String entry, String closeHandle) {
}
