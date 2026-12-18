package com.example.smart_medical_system.dto;

import lombok.Data;

@Data
public class PrescriptionPayRequest {
    /**
     * 模拟支付方式：WECHAT / ALIPAY / MEDICAL_INSURANCE（0 元处方自动归为 FREE）。
     */
    private String payMethod;
}
