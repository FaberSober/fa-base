package com.faber.api.base.icon;

import com.faber.core.exception.BuzzException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

public final class IconImage {
    public static final int MAX_BYTES = 100 * 1024;

    private IconImage() {}

    public static void validate(String name, long size, InputStream source) {
        try (source) {
            if (size <= 0 || size > MAX_BYTES) throw invalid();
            byte[] bytes = source.readNBytes(MAX_BYTES + 1);
            if (bytes.length != size || name == null || !name.contains(".")) throw invalid();
            String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw invalid();
                var reader = readers.next();
                try {
                    String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!format.equals(ext.equals("jpg") ? "jpeg" : ext)) throw invalid();
                    switch (format) {
                        case "png" -> checkChunks(bytes, false);
                        case "webp" -> checkChunks(bytes, true);
                        case "jpeg" -> { }
                        default -> throw invalid();
                    }
                    reader.setInput(input);
                    if (reader.getWidth(0) > 512 || reader.getHeight(0) > 512 || reader.read(0) == null) throw invalid();
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw invalid();
        }
    }

    // ImageIO 可能只解码首帧，按 PNG / RIFF 块边界检查动画标记。
    private static void checkChunks(byte[] bytes, boolean webp) {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        if (webp) data.order(ByteOrder.LITTLE_ENDIAN);
        for (int pos = webp ? 12 : 8; pos < bytes.length;) {
            if (bytes.length - pos < 8) throw invalid();
            int length = data.getInt(webp ? pos + 4 : pos);
            int type = data.getInt(webp ? pos : pos + 4);
            if (length < 0 || length > bytes.length || (webp
                    ? type == 0x4d494e41 || type == 0x464d4e41
                    : type == 0x6163544c)) throw invalid();
            pos += length + (webp ? 8 + (length & 1) : 12);
            if (pos > bytes.length) throw invalid();
        }
    }

    private static BuzzException invalid() {
        return new BuzzException("请选择不超过 100 KB、512 × 512 像素的静态 PNG、JPEG 或 WebP 图片");
    }
}
