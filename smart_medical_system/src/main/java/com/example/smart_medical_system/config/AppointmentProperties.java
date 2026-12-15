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

    /**
     * 同一患者挂号防并发重复提交短锁过期时间（秒），默认 10 秒。
     */
    private long createLockTtlSeconds = 10;

    /**
     * 是否开启挂号号源 Redis + Lua 原子预扣（开启后先走 Redis 预扣再同步落库，Redis 异常时自动降级 DB）。
     */
    private boolean stockPreDeductEnabled = true;

    /**
     * Redis 预扣号源定时对账校准间隔（毫秒），默认 5 分钟。
     */
    private long stockReconcileIntervalMs = 300000;

    /**
     * 排班号源首次懒加载回源预热互斥锁过期时间（秒），默认 5 秒。
     */
    private long stockInitLockTtlSeconds = 5;

    /**
     * Redis 预扣号源与已预约集合默认保底过期时间（小时），默认 24 小时。
     */
    private long stockTtlHours = 24;

    public long getEffectiveUnpaidTimeoutMinutes() {
        return Math.max(1L, unpaidTimeoutMinutes);
    }

    public long getEffectiveCreateLockTtlSeconds() {
        return Math.max(3L, createLockTtlSeconds);
    }

    public long getEffectiveStockInitLockTtlSeconds() {
        return Math.max(2L, stockInitLockTtlSeconds);
    }

    public long getEffectiveStockTtlHours() {
        return Math.max(1L, stockTtlHours);
    }
}
