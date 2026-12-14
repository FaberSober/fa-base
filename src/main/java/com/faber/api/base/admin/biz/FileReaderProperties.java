package com.faber.api.base.admin.biz;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Set;

@Getter
@Setter
@Component
@ConfigurationProperties("fa.file-reader")
public class FileReaderProperties {
    private String engine = "kk";
    private Set<String> formats = Set.of("pdf");
    private Set<String> users = Set.of();
    private boolean fallback = true;
    private String tenant;
    private String source;
    private String endpoint;
    private String origin;
    private String key;
    private int timeoutSeconds = 25;
}
