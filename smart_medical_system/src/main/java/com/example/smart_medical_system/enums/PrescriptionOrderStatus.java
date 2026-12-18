package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

/**
 * 处方结算与发药单状态枚举。
 */
public enum PrescriptionOrderStatus {
    UNPAID("UNPAID", "待缴费"),
    PAID("PAID", "已缴费待取药"),
    DISPENSED("DISPENSED", "已发药");

    @EnumValue
    @JsonValue
    private final String code;
    private final String label;

    PrescriptionOrderStatus(String code, String label) {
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

    public static Optional<PrescriptionOrderStatus> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (PrescriptionOrderStatus status : values()) {
            if (status.code.equalsIgnoreCase(normalized)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
