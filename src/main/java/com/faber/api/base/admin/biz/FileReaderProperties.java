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
    private Set<String> formats;
    private String excelMode = "table";
    private Set<String> users = Set.of();
}
