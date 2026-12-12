package com.faber.config.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class ApiLogPrivacy {
    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Pattern SECRET = Pattern.compile(
            "password|passwd|pwd|token|secret|authorization|cookie|apikey|privatekey|credential|ticket|captcha|verifycode|smscode|otp");
    private static final List<String> HEADERS = List.of("Content-Type", "Accept", "Accept-Language", "User-Agent");

    private ApiLogPrivacy() {}

    static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? "[unmapped]" : pattern.toString();
    }

    static boolean allowBody(HttpServletRequest request) {
        String route = route(request).toLowerCase(Locale.ROOT);
        return !route.equals("[unmapped]") && !route.contains("/auth/") && !route.contains("login")
                && !SECRET.matcher(route.replace("-", "").replace("_", "")).find();
    }

    static String headers(HttpServletRequest request) {
        ObjectNode headers = JSON.createObjectNode();
        for (String name : HEADERS) {
            String value = request.getHeader(name);
            if (value != null) headers.put(name, value);
        }
        return headers.toString();
    }

    static String json(String body) {
        if (body == null || body.isBlank() || body.length() > 16384) return "";
        try {
            JsonNode data = JSON.readTree(body);
            if (!data.isContainerNode()) return "";
            redact(data);
            return data.toString();
        } catch (JsonProcessingException e) {
            // 非 JSON 或不完整的正文不能安全脱敏。
            return "";
        }
    }

    private static void redact(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.fields().forEachRemaining(entry -> {
                String key = entry.getKey().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
                if (SECRET.matcher(key).find()) object.put(entry.getKey(), "***");
                else redact(entry.getValue());
            });
        } else if (node.isArray()) {
            node.forEach(ApiLogPrivacy::redact);
        }
    }
}
