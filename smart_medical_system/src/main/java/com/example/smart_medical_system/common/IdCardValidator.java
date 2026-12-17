package com.example.smart_medical_system.common;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 中国大陆 18 位居民身份证号校验工具（遵循 GB 11643-1999 校验码规则）。
 */
public final class IdCardValidator {

    private static final Pattern ID_CARD_18_PATTERN = Pattern.compile(
            "^[1-9]\\d{5}(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[0-9X]$"
    );
    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private IdCardValidator() {
    }

    /**
     * 规范化并严格校验 18 位身份证号（去除首尾空格、末位小写 x 转大写 X）。
     */
    public static String normalizeAndValidate(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return "";
        }
        if (!isValid(normalized)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "身份证号格式或校验位不正确");
        }
        return normalized;
    }

    public static boolean isValid(String raw) {
        if (raw == null) {
            return false;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!ID_CARD_18_PATTERN.matcher(normalized).matches()) {
            return false;
        }
        int year = Integer.parseInt(normalized.substring(6, 10));
        int month = Integer.parseInt(normalized.substring(10, 12));
        int day = Integer.parseInt(normalized.substring(12, 14));
        LocalDate birthDate;
        try {
            birthDate = LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return false;
        }
        if (birthDate.isAfter(LocalDate.now())) {
            return false;
        }

        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (normalized.charAt(i) - '0') * WEIGHTS[i];
        }
        char expected = CHECK_CODES[sum % 11];
        return normalized.charAt(17) == expected;
    }
}
