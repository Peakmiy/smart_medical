package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.config.SmsCodeProperties;
import com.example.smart_medical_system.enums.SmsCodeScene;
import com.example.smart_medical_system.service.SmsCodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmsCodeServiceImpl implements SmsCodeService {

    private static final long ONE_DAY_SECONDS = 86_400L;
    private static final long VERIFY_RESULT_OK = 1L;
    private static final long VERIFY_RESULT_LOCKED_OUT = -2L;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> VERIFY_CODE_SCRIPT = new DefaultRedisScript<>();

    static {
        RATE_LIMIT_SCRIPT.setLocation(new ClassPathResource("lua/rate_limit.lua"));
        RATE_LIMIT_SCRIPT.setResultType(Long.class);

        VERIFY_CODE_SCRIPT.setLocation(new ClassPathResource("lua/verify_code.lua"));
        VERIFY_CODE_SCRIPT.setResultType(Long.class);
    }

    private final StringRedisTemplate stringRedisTemplate;
    private final SmsCodeProperties smsCodeProperties;

    @Override
    public void sendCode(String phone, SmsCodeScene scene, String clientIp, Runnable accountPreCheck) {
        SmsCodeScene effectiveScene = resolveScene(scene);
        long cooldownSeconds = smsCodeProperties.getEffectiveSendCooldownSeconds();
        String cooldownKey = RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone;
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(cooldownKey))) {
            throw new BusinessException(
                    ErrorCode.TOO_MANY_REQUESTS,
                    "验证码发送过于频繁，请 " + cooldownSeconds + " 秒后再试"
            );
        }

        String normalizedIp = normalizeIp(clientIp);
        if (normalizedIp != null) {
            checkRateLimit(
                    RedisContents.SMS_SEND_IP_LIMIT_KEY + normalizedIp,
                    smsCodeProperties.getSendIpWindowSeconds(),
                    smsCodeProperties.getSendIpMaxRequests(),
                    "当前网络请求验证码过于频繁，请稍后再试"
            );
        }

        if (accountPreCheck != null) {
            accountPreCheck.run();
        }

        checkRateLimit(
                RedisContents.SMS_SEND_DAILY_LIMIT_KEY + phone,
                ONE_DAY_SECONDS,
                smsCodeProperties.getSendPhoneDailyMax(),
                "今日验证码发送次数已达上限，请明天再试"
        );

        String code = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        long codeTtlSeconds = smsCodeProperties.getEffectiveCodeTtlSeconds();
        stringRedisTemplate.opsForValue().set(
                buildCodeKey(effectiveScene, phone),
                code,
                Duration.ofSeconds(codeTtlSeconds)
        );
        stringRedisTemplate.opsForValue().set(
                cooldownKey,
                "1",
                Duration.ofSeconds(cooldownSeconds)
        );
        // 重新发码后清理当前场景旧的失败计数
        stringRedisTemplate.delete(buildVerifyFailKey(effectiveScene, phone));
        if (smsCodeProperties.isDebugLogEnabled()) {
            log.info("Verification code [{}] for {}: {}", effectiveScene.name(), phone, code);
        }
    }

    @Override
    public void verifyCode(String phone, String code, SmsCodeScene scene, String clientIp) {
        SmsCodeScene effectiveScene = resolveScene(scene);
        String normalizedIp = normalizeIp(clientIp);
        if (normalizedIp != null) {
            checkRateLimit(
                    RedisContents.SMS_VERIFY_IP_LIMIT_KEY + normalizedIp,
                    smsCodeProperties.getVerifyIpWindowSeconds(),
                    smsCodeProperties.getVerifyIpMaxRequests(),
                    "验证尝试过于频繁，请稍后再试"
            );
        }

        checkRateLimit(
                RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone,
                smsCodeProperties.getVerifyPhoneWindowSeconds(),
                smsCodeProperties.getVerifyPhoneMaxRequests(),
                "该手机号验证尝试过于频繁，请稍后再试"
        );

        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_VERIFY_CODE);
        }

        Long result = stringRedisTemplate.execute(
                VERIFY_CODE_SCRIPT,
                Arrays.asList(
                        buildCodeKey(effectiveScene, phone),
                        buildVerifyFailKey(effectiveScene, phone)
                ),
                code.trim(),
                String.valueOf(smsCodeProperties.getEffectiveMaxVerifyAttempts()),
                String.valueOf(smsCodeProperties.getEffectiveCodeTtlSeconds())
        );

        if (Long.valueOf(VERIFY_RESULT_OK).equals(result)) {
            return;
        }
        if (Long.valueOf(VERIFY_RESULT_LOCKED_OUT).equals(result)) {
            log.warn("短信验证码错误次数达到上限，已强制失效: scene={}, phone={}, ip={}",
                    effectiveScene.name(), phone, normalizedIp);
            throw new BusinessException(
                    ErrorCode.INVALID_VERIFY_CODE,
                    "验证码错误次数过多，已失效，请重新获取"
            );
        }
        throw new BusinessException(ErrorCode.INVALID_VERIFY_CODE);
    }

    private SmsCodeScene resolveScene(SmsCodeScene scene) {
        return scene == null ? SmsCodeScene.REGISTER : scene;
    }

    private String buildCodeKey(SmsCodeScene scene, String phone) {
        return RedisContents.LOGIN_CODE_KEY + scene.getKeySegment() + ":" + phone;
    }

    private String buildVerifyFailKey(SmsCodeScene scene, String phone) {
        return RedisContents.SMS_VERIFY_FAIL_KEY + scene.getKeySegment() + ":" + phone;
    }

    private void checkRateLimit(String key, long windowSeconds, int maxRequests, String errorMessage) {
        if (windowSeconds <= 0 || maxRequests <= 0) {
            return;
        }
        Long count = stringRedisTemplate.execute(
                RATE_LIMIT_SCRIPT,
                Collections.singletonList(key),
                String.valueOf(windowSeconds)
        );
        if (count != null && count > maxRequests) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, errorMessage);
        }
    }

    private String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return null;
        }
        String sanitized = clientIp.trim().replaceAll("[^0-9a-fA-F.:_-]", "");
        if (sanitized.isEmpty()) {
            return null;
        }
        return sanitized.length() > 64 ? sanitized.substring(0, 64) : sanitized;
    }
}
