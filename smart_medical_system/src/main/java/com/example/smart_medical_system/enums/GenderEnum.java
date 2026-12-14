package com.example.smart_medical_system.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Optional;

public enum GenderEnum {
    UNKNOWN(0, "Unknown"),
    MALE(1, "Male"),
    FEMALE(2, "Female");

    @EnumValue
    @JsonValue
    private final int code;
    private final String desc;

    GenderEnum(int code, String desc) { this.code = code; this.desc = desc; }
    public int getCode() { return code; }
    public String getDesc() { return desc; }

    public static Optional<GenderEnum> fromCode(Integer code) {
        if (code == null) {
            return Optional.empty();
        }
        for (GenderEnum gender : values()) {
            if (gender.code == code) {
                return Optional.of(gender);
            }
        }
        return Optional.empty();
    }

    public static boolean isValid(Integer code) {
        return fromCode(code).isPresent();
    }
}
