package com.example.smart_medical_system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "sms.code")
public class SmsCodeProperties {

    /** 验证码有效期（秒），默认 5 分钟 */
    private long codeTtlSeconds = 300;

    /** 同一手机号发送冷却（秒），默认 60 秒 */
    private long sendCooldownSeconds = 60;

    /** 单条验证码最大允许错误尝试次数，达到上限立即作废，默认 5 次 */
    private int maxVerifyAttempts = 5;

    /** 单手机号校验限流窗口（秒），默认 15 分钟 */
    private long verifyPhoneWindowSeconds = 900;

    /** 单手机号校验限流窗口内最大请求次数，默认 10 次 */
    private int verifyPhoneMaxRequests = 10;

    /** 单 IP 校验限流窗口（秒），默认 60 秒 */
    private long verifyIpWindowSeconds = 60;

    /** 单 IP 校验限流窗口内最大请求次数，默认 20 次 */
    private int verifyIpMaxRequests = 20;

    /** 单手机号每日最大发送次数（24 小时窗口），默认 10 次 */
    private int sendPhoneDailyMax = 10;

    /** 单 IP 发码限流窗口（秒），默认 60 秒 */
    private long sendIpWindowSeconds = 60;

    /** 单 IP 发码限流窗口内最大请求次数，默认 10 次 */
    private int sendIpMaxRequests = 10;

    /** 是否在日志中输出模拟短信验证码（仅开发/演示环境开启，生产环境应设为 false） */
    private boolean debugLogEnabled = true;

    public long getEffectiveCodeTtlSeconds() {
        return Math.max(30L, codeTtlSeconds);
    }

    public long getEffectiveSendCooldownSeconds() {
        return Math.max(1L, sendCooldownSeconds);
    }

    public int getEffectiveMaxVerifyAttempts() {
        return Math.max(1, maxVerifyAttempts);
    }
}
