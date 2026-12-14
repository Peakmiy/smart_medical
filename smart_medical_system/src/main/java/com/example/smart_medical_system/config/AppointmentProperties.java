package com.example.smart_medical_system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "appointment")
public class AppointmentProperties {

    /**
     * 未支付预约单超时自动取消时间（分钟），默认 15 分钟。
     */
    private long unpaidTimeoutMinutes = 15;

    /**
     * Redis ZSet 延时队列轮询间隔（毫秒），默认 5 秒。
     */
    private long delayPollIntervalMs = 5000;

    /**
     * 数据库兜底扫描间隔（毫秒），默认 60 秒。
     */
    private long dbFallbackIntervalMs = 60000;

    /**
     * Redis ZSet 延时队列 Key。
     */
    private String delayQueueKey = "appointment:unpaid:delay";

    public long getEffectiveUnpaidTimeoutMinutes() {
        return Math.max(1L, unpaidTimeoutMinutes);
    }
}
