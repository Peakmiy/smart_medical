package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

public enum AppointmentStatus {
    UNPAID("UNPAID", "Unpaid"),
    PAID("PAID", "Paid"),
    IN_PROGRESS("IN_PROGRESS", "In Progress"),
    COMPLETED("COMPLETED", "Completed"),
    CANCELLED("CANCELLED", "Cancelled");

    @EnumValue
    @JsonValue
    private final String code;
    private final String desc;

    AppointmentStatus(String code, String desc) { this.code = code; this.desc = desc; }
    public String getCode() { return code; }
    public String getDesc() { return desc; }

    public boolean matches(String value) {
        return this.code.equals(value);
    }

    public static Optional<AppointmentStatus> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (AppointmentStatus status : values()) {
            if (status.code.equalsIgnoreCase(normalized)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }

    public static boolean isCancellable(String status) {
        return UNPAID.matches(status) || PAID.matches(status);
    }

    public static boolean canWriteMedicalRecord(String status) {
        return IN_PROGRESS.matches(status) || COMPLETED.matches(status);
    }
}
