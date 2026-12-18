package com.example.smart_medical_system.dto;

import lombok.Data;

/**
 * 患者预约挂号支付请求体（模拟收银台）。
 */
@Data
public class AppointmentPayRequest {
    /**
     * 支付方式：WECHAT / ALIPAY / MEDICAL_INSURANCE（留空默认 WECHAT）。
     */
    private String payMethod;
}
