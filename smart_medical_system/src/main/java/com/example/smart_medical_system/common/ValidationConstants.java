package com.example.smart_medical_system.common;

public final class ValidationConstants {
    public static final String PHONE_REGEX = "^1[3-9]\\d{9}$";
    public static final String PHONE_REQUIRED_MSG = "请输入手机号";
    public static final String PHONE_INVALID_MSG = "请输入正确的手机号";
    public static final String VERIFY_CODE_REGEX = "^\\d{6}$";
    public static final String VERIFY_CODE_REQUIRED_MSG = "请输入验证码";
    public static final String VERIFY_CODE_INVALID_MSG = "请输入 6 位数字验证码";

    private ValidationConstants() {
    }
}
