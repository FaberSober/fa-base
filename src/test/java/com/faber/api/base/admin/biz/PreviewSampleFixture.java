package com.faber.api.base.admin.biz;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.net.URLClassLoader;
import java.nio.file.Path;
import java.net.URL;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 未随宿主部署示例时，仅为当前测试提供资源，仍走真实的白名单、取流和 ZIP 解析。 */
final class PreviewSampleFixture implements BeforeEachCallback, AfterEachCallback {
    private ClassLoader previous;
    private URLClassLoader loader;
    private Path directory;

    @Override
    public void beforeEach(ExtensionContext context) throws Exception {
        previous = Thread.currentThread().getContextClassLoader();
        directory = Files.createTempDirectory("preview-samples");
        var samples = Files.createDirectory(directory.resolve("preview-samples"));
        for (String key : new String[]{"minutes.doc", "survey.docx", "route.ppt", "review.pptx"}) {
            Files.writeString(samples.resolve(key), "Office metadata fixture");
        }
        Files.writeString(samples.resolve("sample.pdf"), "%PDF-test");
        try (var zip = new ZipOutputStream(Files.newOutputStream(samples.resolve("field.zip")))) {
            zip.putNextEntry(new ZipEntry("sample.txt"));
            zip.write(65);
            zip.closeEntry();
        }
        loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, previous);
        Thread.currentThread().setContextClassLoader(loader);
    }

    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        Thread.currentThread().setContextClassLoader(previous);
        if (loader != null) loader.close();
        if (directory != null) org.springframework.util.FileSystemUtils.deleteRecursively(directory);
    }
}
