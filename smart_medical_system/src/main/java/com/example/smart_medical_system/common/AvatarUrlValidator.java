package com.example.smart_medical_system.common;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * 头像地址安全校验工具：仅允许本站相对上传路径 (/uploads/...) 或 http(s) 绝对 URL，阻止危险协议与路径穿越。
 */
public final class AvatarUrlValidator {

    private static final int MAX_LENGTH = 500;

    private AvatarUrlValidator() {
    }

    /**
     * 校验并规范化头像 URL。
     * <ul>
     *   <li>{@code null}：返回 {@code null}，表示调用方未修改头像</li>
     *   <li>空白字符串：返回 {@code ""}，表示调用方希望清空头像</li>
     *   <li>合法路径/URL：返回 trim 后的字符串</li>
     * </ul>
     */
    public static String normalizeAndValidate(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址过长");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址格式不正确");
            }
        }
        if (trimmed.startsWith("/uploads/")) {
            if (trimmed.contains("..") || trimmed.contains("\\")) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址格式不正确");
            }
            return trimmed;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            try {
                URI uri = new URI(trimmed);
                if (uri.getHost() == null || uri.getHost().isBlank()) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址格式不正确");
                }
                return trimmed;
            } catch (URISyntaxException e) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址格式不正确");
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "头像地址仅支持站内上传路径或 http/https 链接");
    }
}
