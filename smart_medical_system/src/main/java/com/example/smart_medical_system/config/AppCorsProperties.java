package com.example.smart_medical_system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一 HTTP 与 WebSocket 跨域白名单配置（避免生产环境暴露通配符 "*" 敞口）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.cors")
public class AppCorsProperties {

    private List<String> allowedOriginPatterns = new ArrayList<>(List.of(
            "http://localhost:5173",
            "http://127.0.0.1:5173",
            "http://localhost:4173",
            "http://127.0.0.1:4173"
    ));

    public List<String> getEffectiveAllowedOriginPatterns() {
        if (allowedOriginPatterns == null) {
            return List.of("http://localhost:5173", "http://127.0.0.1:5173");
        }
        List<String> cleaned = allowedOriginPatterns.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .toList();
        return cleaned.isEmpty()
                ? List.of("http://localhost:5173", "http://127.0.0.1:5173")
                : cleaned;
    }
}
