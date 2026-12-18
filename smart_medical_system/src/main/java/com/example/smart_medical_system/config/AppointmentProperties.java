package com.example.smart_medical_system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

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

    /**
     * 按医生职称分级的默认挂号费配置（单位：元）。
     */
    private DefaultFee defaultFee = new DefaultFee();

    @Data
    public static class DefaultFee {
        private BigDecimal attending = new BigDecimal("15.00");
        private BigDecimal associateChief = new BigDecimal("30.00");
        private BigDecimal chief = new BigDecimal("50.00");
        private BigDecimal fallback = new BigDecimal("15.00");
    }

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

    public BigDecimal getEffectiveFallbackFee() {
        return normalizeFee(defaultFee == null ? null : defaultFee.getFallback(), new BigDecimal("15.00"));
    }

    public BigDecimal resolveDefaultFeeByTitle(String title) {
        DefaultFee cfg = defaultFee == null ? new DefaultFee() : defaultFee;
        if (title != null) {
            String trimmed = title.trim();
            if ("主任医师".equals(trimmed)) {
                return normalizeFee(cfg.getChief(), new BigDecimal("50.00"));
            }
            if ("副主任医师".equals(trimmed)) {
                return normalizeFee(cfg.getAssociateChief(), new BigDecimal("30.00"));
            }
            if ("主治医师".equals(trimmed)) {
                return normalizeFee(cfg.getAttending(), new BigDecimal("15.00"));
            }
        }
        return getEffectiveFallbackFee();
    }

    public Map<String, BigDecimal> getTitleDefaultFeeMap() {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        map.put("主治医师", resolveDefaultFeeByTitle("主治医师"));
        map.put("副主任医师", resolveDefaultFeeByTitle("副主任医师"));
        map.put("主任医师", resolveDefaultFeeByTitle("主任医师"));
        return map;
    }

    private BigDecimal normalizeFee(BigDecimal value, BigDecimal defaultVal) {
        BigDecimal effective = (value == null || value.compareTo(BigDecimal.ZERO) < 0) ? defaultVal : value;
        return effective.setScale(2, RoundingMode.HALF_UP);
    }
}
