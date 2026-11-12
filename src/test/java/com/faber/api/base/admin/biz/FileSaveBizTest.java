package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.entity.FileSave;
import org.dromara.x.file.storage.core.FileStorageService;
import org.dromara.x.file.storage.core.platform.LocalPlusFileStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileSaveBizTest {
    @TempDir Path temp;

    @Test void resolvesLocalFileFromMetadataInsteadOfPublicUrl() throws Exception {
        var local = new LocalPlusFileStorage();
        local.setStoragePath(temp + File.separator);
        var storage = mock(FileStorageService.class);
        when(storage.getFileStorage("local-plus-1")).thenReturn(local);
        var biz = new FileSaveBiz();
        ReflectionTestUtils.setField(biz, "fileStorageService", storage);

        var fileSave = new FileSave();
        fileSave.setPlatform("local-plus-1");
        fileSave.setBasePath("local-plus/");
        fileSave.setPath("zkxt/import/archive-1/");
        fileSave.setFilename("batch.zip");
        fileSave.setUrl("https://files.example/local-plus/zkxt/import/archive-1/batch.zip");
        Path expected = temp.resolve("local-plus/zkxt/import/archive-1/batch.zip");
        Files.createDirectories(expected.getParent());
        Files.writeString(expected, "zip");

        assertEquals(expected.toFile().getCanonicalFile(), biz.getFileObj(fileSave).getCanonicalFile());
    }
}
