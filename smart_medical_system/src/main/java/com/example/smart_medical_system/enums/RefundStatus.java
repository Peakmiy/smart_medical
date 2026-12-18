package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

/**
 * 挂号单退款状态枚举。
 */
public enum RefundStatus {
    NONE("NONE", "未退款"),
    REFUNDED("REFUNDED", "已退款");

    @EnumValue
    @JsonValue
    private final String code;
    private final String label;

    RefundStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public boolean matches(String value) {
        return value != null && this.code.equalsIgnoreCase(value.trim());
    }

    public static Optional<RefundStatus> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (RefundStatus status : values()) {
            if (status.code.equalsIgnoreCase(normalized)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
