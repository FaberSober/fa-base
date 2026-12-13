package com.faber.api.base.icon;

import com.faber.api.base.admin.biz.FileSaveBiz;
import com.faber.core.exception.BuzzException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.file.Files;

@Component
@RequiredArgsConstructor
public class IconValidator {
    private final FileSaveBiz files;

    public void validate(FaIcon icon) {
        if (icon == null) return;
        String value = icon.value();
        if (icon.type() == null || value == null || value.isBlank()) throw new BuzzException("图标内容不能为空");
        if (icon.color() != null && !icon.color().matches("#[0-9a-fA-F]{6}")) throw new BuzzException("图标颜色无效");
        switch (icon.type()) {
            case "builtin" -> {
                if (value.length() > 255) throw new BuzzException("图标标识过长");
            }
            case "svg" -> IconSvg.validate(value);
            case "image" -> {
                if (icon.color() != null || !value.matches("[0-9]{1,20}")) throw new BuzzException("图片图标配置无效");
                var file = files.getById(value);
                if (file == null || file.getSize() == null || file.getSize() > IconImage.MAX_BYTES) {
                    throw new BuzzException("图标文件不存在或超过 100 KB");
                }
                var path = files.getFileObj(file).toPath();
                try {
                    IconImage.validate(file.getOriginalFilename(), file.getSize(), Files.newInputStream(path));
                } catch (IOException e) {
                    throw new BuzzException("读取图标文件失败");
                } finally {
                    if (!file.getPlatform().startsWith("local-")) cn.hutool.core.io.FileUtil.del(path.toFile());
                }
            }
            default -> throw new BuzzException("图标类型无效");
        }
    }
}
