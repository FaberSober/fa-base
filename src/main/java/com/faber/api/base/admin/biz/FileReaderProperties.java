package com.faber.api.base.admin.biz;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Set;

@Getter
@Setter
@Component
@ConfigurationProperties("fa.file-reader")
public class FileReaderProperties {
    private Set<String> formats;
    private String appId;
    private String appKey;
    private String excelMode = "table";
    private Set<String> users = Set.of();
    private String tenant;
    private String source;
    private String key;
    private String endpoint;
    private String origin;
    private int timeoutSeconds = 25;

    // 部分应用配置也必须走新版校验，避免误用旧版密钥。
    boolean managed() {
        return (appId != null && !appId.isBlank()) || (appKey != null && !appKey.isBlank());
    }

    public boolean configured() {
        if (!validOrigin(endpoint) || !validOrigin(origin) || timeoutSeconds <= 0) return false;
        if (managed()) {
            return appId != null && appId.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")
                    && appKey != null && appKey.matches("[!-~]{32,}");
        }
        return tenant != null && !tenant.isBlank() && source != null && !source.isBlank()
                && key != null && key.matches("[!-~]{32,}");
    }

    private static boolean validOrigin(String value) {
        if (value == null || !value.matches("https?://[^/?#]+")) return false;
        try {
            URI uri = URI.create(value);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getPort() != 0 && uri.getPort() <= 65535;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
