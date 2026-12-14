package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

public enum SenderType {
    PATIENT("PATIENT"),
    DOCTOR("DOCTOR");

    @EnumValue
    @JsonValue
    private final String code;

    SenderType(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public boolean matches(String value) {
        return this.code.equals(value);
    }

    public static Optional<SenderType> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (SenderType type : values()) {
            if (type.code.equalsIgnoreCase(normalized)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
