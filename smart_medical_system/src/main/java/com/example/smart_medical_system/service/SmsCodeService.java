package com.example.smart_medical_system.service;

public interface SmsCodeService {

    /**
     * 发送短信验证码（含冷却、单 IP 限流、单手机号每日上限）
     */
    void sendCode(String phone, String clientIp);

    /**
     * 原子校验短信验证码（含单 IP 限流、单手机号校验限流、失败次数上限作废）
     */
    void verifyCode(String phone, String code, String clientIp);
}
