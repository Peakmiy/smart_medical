package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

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
}
