package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.entity.FileSave;
import com.faber.core.exception.BuzzException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaTypeFactory;

import java.io.IOException;
import java.util.Set;

/** 只允许读取 fa-demo 中列出的公开示例，禁止按路径或上传文件 ID 取件。 */
final class PreviewSamples {
    private static final Set<String> KEYS = Set.of(
            "mountains.pdf", "sample.pdf", "minutes.doc", "survey.docx", "route.ppt", "review.pptx",
            "records.xlsx", "birds.csv", "trail.tsv", "field.zip", "sunset.jpg", "compass.png",
            "orbit.gif", "moon.webp", "stream.mp3", "spectrum.mp4", "journal.txt", "station.log.txt",
            "guide.md", "lake.json");

    private PreviewSamples() {}

    static boolean contains(String key) {
        return key != null && KEYS.contains(key);
    }

    static ClassPathResource resource(String key) {
        if (!contains(key)) throw new BuzzException("未知预览示例");
        return new ClassPathResource("preview-samples/" + key);
    }

    static FileSave file(FilePreviewTicketBiz.PreviewGrant grant) {
        String key = grant.getSampleKey();
        var resource = resource(key);
        String name = "station.log.txt".equals(key) ? "station.log" : key;
        FileSave file = new FileSave();
        file.setId(grant.getFileId());
        file.setCrtUser(grant.getUserId());
        file.setOriginalFilename(name);
        file.setExt(name.substring(name.lastIndexOf('.') + 1));
        file.setContentType(MediaTypeFactory.getMediaType(name).map(Object::toString).orElse("application/octet-stream"));
        try {
            file.setSize(resource.contentLength());
        } catch (IOException ex) {
            throw new BuzzException("预览示例未部署");
        }
        return file;
    }
}
