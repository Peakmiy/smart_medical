package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

public enum ConsultationStatus {
    IN_PROGRESS("IN_PROGRESS", "In Progress"),
    COMPLETED("COMPLETED", "Completed");

    @EnumValue
    @JsonValue
    private final String code;
    private final String desc;

    ConsultationStatus(String code, String desc) { this.code = code; this.desc = desc; }
    public String getCode() { return code; }
    public String getDesc() { return desc; }

    public boolean matches(String value) {
        return this.code.equals(value);
    }

    public static Optional<ConsultationStatus> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (ConsultationStatus status : values()) {
            if (status.code.equalsIgnoreCase(normalized)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
