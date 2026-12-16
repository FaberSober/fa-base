package com.faber.api.base.admin.service;

import com.faber.core.exception.BuzzException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class PreviewArchiveTest {
    public static byte[] zip(String... names) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                if (!name.endsWith("/")) zip.write(name.getBytes());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    @Test void stableIndicesExcludeDirectoriesAndCannotReadDisabledEntries() throws Exception {
        byte[] data = zip("a/", "a/说明.md", "x.zip", "script.html");
        var index = PreviewArchive.index(data);
        assertEquals(3, index.entries().size());
        assertEquals("a/说明.md", index.entries().get(0).path());
        assertArrayEquals("a/说明.md".getBytes(), PreviewArchive.member(data, index.revision(), 0).bytes());
        for (int i : new int[]{-1, 1, 2, 3}) {
            assertThrows(BuzzException.class, () -> PreviewArchive.member(data, index.revision(), i));
        }
        assertThrows(BuzzException.class, () -> PreviewArchive.member(zip("other.md"), index.revision(), 0));
    }

    @Test void rejectsInvalidPathsAndOversizedDirectories() {
        for (String path : new String[]{"../x", "a/../x", "/x", "C:/x", "a//b", "x\u0001", "a\\b", "a/".repeat(13) + "x"}) {
            assertThrows(BuzzException.class, () -> PreviewArchive.index(zip(path)), path);
        }
        assertThrows(BuzzException.class, () -> PreviewArchive.index(zip(
                java.util.stream.IntStream.range(0, 501).mapToObj(i -> i + ".txt").toArray(String[]::new))));
    }

    @Test void validatesOleAndWorkbookParts() throws Exception {
        try (var book = new HSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            book.createSheet();
            book.write(bytes);
            PreviewArchive.checkSheet("xls", bytes.toByteArray());
        }
        assertThrows(BuzzException.class, () -> PreviewArchive.checkSheet("xls", "Workbook".getBytes()));
        assertThrows(BuzzException.class, () -> PreviewArchive.checkSheet("xlsx", zip("xl/workbook.xml")));
        assertThrows(BuzzException.class, () -> PreviewArchive.checkSheet("csv", new byte[]{0}));
        PreviewArchive.checkSheet("xlsx", zip("[Content_Types].xml", "xl/workbook.xml"));
    }

    @Test void validatesActualInflationAndDeclaredBudget() throws Exception {
        byte[] data = zip("[Content_Types].xml", "xl/workbook.xml");
        var buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int central = buf.getInt(data.length - 6);
        for (int size : new int[]{1, 49 * 1024 * 1024}) {
            buf.putInt(central + 24, size);
            assertThrows(BuzzException.class, () -> PreviewArchive.checkSheet("xlsx", data));
        }
    }
}
