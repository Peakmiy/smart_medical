package com.example.smart_medical_system.enums;

import lombok.Getter;

@Getter
public enum SmsCodeScene {
    REGISTER("register"),
    LOGIN("login"),
    RESET_PASSWORD("reset_password");

    private final String keySegment;

    SmsCodeScene(String keySegment) {
        this.keySegment = keySegment;
    }
}
