package com.example.smart_medical_system.service;

import com.example.smart_medical_system.enums.SmsCodeScene;

public interface SmsCodeService {

    /**
     * 发送短信验证码（含冷却、单 IP 限流、单手机号每日上限）
     */
    default void sendCode(String phone, SmsCodeScene scene, String clientIp) {
        sendCode(phone, scene, clientIp, null);
    }

    /**
     * 发送短信验证码（在冷却与 IP 限流之后、扣减单号每日配额之前执行前置账号校验）
     */
    void sendCode(String phone, SmsCodeScene scene, String clientIp, Runnable accountPreCheck);

    /**
     * 原子校验指定场景的短信验证码（含单 IP 限流、单手机号校验限流、失败次数上限作废）
     */
    void verifyCode(String phone, String code, SmsCodeScene scene, String clientIp);
}
