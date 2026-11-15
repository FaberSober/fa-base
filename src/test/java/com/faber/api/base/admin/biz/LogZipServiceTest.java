package com.faber.api.base.admin.biz;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class LogZipServiceTest {
    @TempDir Path root;
    private final LogZipService service = new LogZipService();

    @Test
    void packagesAllFilesWithinInclusiveDateRange() throws Exception {
        create("error/2026/11/14/springboot.0.log");
        create("error/2026/11/15/springboot.0.log");
        create("error/2026/11/15/springboot.1.log");
        create("error/2026/11/16/springboot.0.log");
        create("total/2026/11/15/springboot.0.log");
        var files = service.findFiles(root, "error", "2026-11-14", "2026-11-15");
        assertEquals(3, files.size());
        var output = new ByteArrayOutputStream();
        service.writeZip(root, files, output);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            assertEquals("error/2026/11/14/springboot.0.log", zip.getNextEntry().getName());
            assertEquals("error/2026/11/15/springboot.0.log", zip.getNextEntry().getName());
            assertEquals("error/2026/11/15/springboot.1.log", zip.getNextEntry().getName());
            assertNull(zip.getNextEntry());
        }
    }

    @Test
    void rejectsInvalidOrEmptyRequests() {
        assertThrows(RuntimeException.class, () -> service.findFiles(root, "../error", "2026-11-14", "2026-11-15"));
        assertThrows(RuntimeException.class, () -> service.findFiles(root, "error", "bad", "2026-11-15"));
        assertThrows(RuntimeException.class, () -> service.findFiles(root, "error", "2026-11-15", "2026-11-14"));
        assertThrows(RuntimeException.class, () -> service.findFiles(root, "error", "2026-11-14", "2026-11-15"));
    }

    private void create(String name) throws Exception {
        Path file = root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "test log");
    }
}
