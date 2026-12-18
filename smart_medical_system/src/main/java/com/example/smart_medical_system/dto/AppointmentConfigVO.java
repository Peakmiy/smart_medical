package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 预约公开配置（供前端动态展示支付超时提示、倒计时兜底计算及职称默认挂号费）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentConfigVO {
    private long unpaidTimeoutMinutes;
    private Map<String, BigDecimal> titleDefaultFees;
    private BigDecimal fallbackFee;

    public AppointmentConfigVO(long unpaidTimeoutMinutes) {
        this.unpaidTimeoutMinutes = unpaidTimeoutMinutes;
    }
}
