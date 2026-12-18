package com.example.smart_medical_system.common;

import java.util.Locale;
import java.util.Set;

/**
 * 问诊图片地址安全校验工具：仅允许本站问诊图片上传路径（默认 /uploads/consultations/...），
 * 阻止外链、危险协议、查询片段注入与路径穿越。
 */
public final class ConsultationImageUrlValidator {

    private static final int MAX_LENGTH = 500;
    private static final String DEFAULT_URL_PREFIX = "/uploads";
    private static final String CONSULTATION_SUB_DIR = "/consultations/";
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    private ConsultationImageUrlValidator() {
    }

    /**
     * 使用默认静态资源前缀（/uploads）校验并规范化问诊图片 URL。
     * 返回 {@code null} 表示未附带图片。
     */
    public static String normalizeAndValidate(String raw) {
        return normalizeAndValidate(raw, DEFAULT_URL_PREFIX);
    }

    /**
     * 使用指定静态资源前缀校验并规范化问诊图片 URL。
     * 返回 {@code null} 表示未附带图片。
     */
    public static String normalizeAndValidate(String raw, String urlPrefix) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "图片地址过长");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "图片地址格式不正确");
            }
        }

        String normalizedPrefix = normalizePrefix(urlPrefix);
        String requiredPrefix = normalizedPrefix + CONSULTATION_SUB_DIR;
        if (!trimmed.startsWith(requiredPrefix)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "问诊图片仅支持站内上传路径");
        }

        String relative = trimmed.substring(requiredPrefix.length());
        if (relative.isEmpty()
                || relative.contains("..")
                || relative.contains("\\")
                || relative.contains("//")
                || relative.contains("?")
                || relative.contains("#")
                || relative.endsWith("/")) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "图片地址格式不正确");
        }

        int dotIdx = relative.lastIndexOf('.');
        int slashIdx = relative.lastIndexOf('/');
        if (dotIdx <= slashIdx + 1 || dotIdx == relative.length() - 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 JPG、PNG、WEBP 格式的问诊图片");
        }
        String ext = relative.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 JPG、PNG、WEBP 格式的问诊图片");
        }

        return trimmed;
    }

    private static String normalizePrefix(String urlPrefix) {
        String prefix = (urlPrefix == null || urlPrefix.isBlank()) ? DEFAULT_URL_PREFIX : urlPrefix.trim();
        if (!prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        while (prefix.endsWith("/") && prefix.length() > 1) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix;
    }
}
