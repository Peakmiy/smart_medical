package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

public enum PeriodEnum {
    AM("AM", "Morning"),
    PM("PM", "Afternoon");

    @EnumValue
    @JsonValue
    private final String code;
    private final String desc;

    PeriodEnum(String code, String desc) { this.code = code; this.desc = desc; }
    public String getCode() { return code; }
    public String getDesc() { return desc; }
}
