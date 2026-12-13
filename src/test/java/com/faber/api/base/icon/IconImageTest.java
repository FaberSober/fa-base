package com.faber.api.base.icon;

import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class IconImageTest {
    private byte[] image(int width, String format) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, 24, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private void check(String name, byte[] bytes) {
        IconImage.validate(name, bytes.length, new ByteArrayInputStream(bytes));
    }

    @Test
    void acceptsStaticImages() throws IOException {
        check("a.png", image(512, "png"));
        check("a.jpg", image(128, "jpeg"));
        check("a.webp", Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA"));
    }

    @Test
    void rejectsInvalidImages() throws IOException {
        byte[] png = image(16, "png");
        assertThrows(BuzzException.class, () -> check("a.jpg", png));
        assertThrows(BuzzException.class, () -> check("a.png", image(513, "png")));
        assertThrows(BuzzException.class, () -> check("a.png", java.util.Arrays.copyOf(png, 102401)));
        System.arraycopy("acTL".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, png, 37, 4);
        assertThrows(BuzzException.class, () -> check("a.png", png));
    }
}
