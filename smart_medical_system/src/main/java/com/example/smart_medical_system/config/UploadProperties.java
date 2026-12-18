package com.example.smart_medical_system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.nio.file.Paths;

@Data
@Component
@ConfigurationProperties(prefix = "app.upload")
public class UploadProperties {

    /**
     * 本地文件存储根目录（支持相对或绝对路径）
     */
    private String baseDir = "./uploads";

    /**
     * 对外访问的 URL 前缀（与 WebMvc 静态资源映射保持一致）
     */
    private String urlPrefix = "/uploads";

    /**
     * 头像文件最大体积（字节），默认 2MB
     */
    private long avatarMaxSizeBytes = 2L * 1024 * 1024;

    /**
     * 问诊图片最大体积（字节），默认 5MB
     */
    private long consultationImageMaxSizeBytes = 5L * 1024 * 1024;

    public Path resolveBasePath() {
        String dir = (baseDir == null || baseDir.isBlank()) ? "./uploads" : baseDir.trim();
        return Paths.get(dir).toAbsolutePath().normalize();
    }

    public String getNormalizedUrlPrefix() {
        String prefix = (urlPrefix == null || urlPrefix.isBlank()) ? "/uploads" : urlPrefix.trim();
        if (!prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        while (prefix.endsWith("/") && prefix.length() > 1) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix;
    }

    public long getEffectiveAvatarMaxSizeBytes() {
        return avatarMaxSizeBytes > 0 ? avatarMaxSizeBytes : 2L * 1024 * 1024;
    }

    public long getEffectiveConsultationImageMaxSizeBytes() {
        return consultationImageMaxSizeBytes > 0 ? consultationImageMaxSizeBytes : 5L * 1024 * 1024;
    }
}
