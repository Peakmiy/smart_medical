package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 预约公开配置（供前端动态展示支付超时提示与倒计时兜底计算）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentConfigVO {
    private long unpaidTimeoutMinutes;
}
