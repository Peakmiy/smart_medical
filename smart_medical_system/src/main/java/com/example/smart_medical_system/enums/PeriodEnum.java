package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;
import java.util.Optional;

public enum PeriodEnum {
    AM("AM", "Morning", "上午"),
    PM("PM", "Afternoon", "下午");

    @EnumValue
    @JsonValue
    private final String code;
    private final String desc;
    private final String label;

    PeriodEnum(String code, String desc, String label) {
        this.code = code;
        this.desc = desc;
        this.label = label;
    }

    public String getCode() { return code; }
    public String getDesc() { return desc; }
    public String getLabel() { return label; }

    public boolean matches(String value) {
        return this.code.equals(value);
    }

    public boolean matchesIgnoreCase(String value) {
        return this.code.equalsIgnoreCase(value);
    }

    public static boolean isValid(String value) {
        return AM.matches(value) || PM.matches(value);
    }

    public static Optional<PeriodEnum> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (PeriodEnum period : values()) {
            if (period.code.equalsIgnoreCase(normalized)) {
                return Optional.of(period);
            }
        }
        return Optional.empty();
    }

    public static Optional<PeriodEnum> parseFlexible(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String p = raw.trim().toUpperCase(Locale.ROOT);
        if (AM.code.equals(p) || AM.label.equals(p) || "早".equals(p)) {
            return Optional.of(AM);
        }
        if (PM.code.equals(p) || PM.label.equals(p) || "午".equals(p)) {
            return Optional.of(PM);
        }
        return Optional.empty();
    }

    public static String formatLabel(String period) {
        return fromCode(period)
                .map(PeriodEnum::getLabel)
                .orElse(period == null ? "" : period);
    }
}
