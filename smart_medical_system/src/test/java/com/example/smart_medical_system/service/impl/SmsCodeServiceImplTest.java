package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.config.SmsCodeProperties;
import com.example.smart_medical_system.enums.SmsCodeScene;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SmsCodeServiceImplTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private SmsCodeProperties properties;
    private SmsCodeServiceImpl smsCodeService;

    @BeforeEach
    void setUp() {
        properties = new SmsCodeProperties();
        smsCodeService = new SmsCodeServiceImpl(stringRedisTemplate, properties);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendCode_storesScopedCodeCooldownAndClearsOldFailCount() {
        String phone = "13800138000";
        String ip = "127.0.0.1";
        when(stringRedisTemplate.hasKey(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone)).thenReturn(false);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_DAILY_LIMIT_KEY + phone)), eq("86400")))
                .thenReturn(1L);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);

        smsCodeService.sendCode(phone, SmsCodeScene.LOGIN, ip);

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq(RedisContents.LOGIN_CODE_KEY + "login:" + phone), codeCaptor.capture(), eq(Duration.ofSeconds(300)));
        assertTrue(codeCaptor.getValue().matches("\\d{6}"));
        verify(valueOps).set(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone, "1", Duration.ofSeconds(60));
        verify(stringRedisTemplate).delete(RedisContents.SMS_VERIFY_FAIL_KEY + "login:" + phone);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendCode_abortsBeforeDailyQuotaWhenAccountPreCheckFails() {
        String phone = "13800138000";
        String ip = "127.0.0.1";
        when(stringRedisTemplate.hasKey(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone)).thenReturn(false);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                smsCodeService.sendCode(phone, SmsCodeScene.LOGIN, ip, () -> {
                    throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "该手机号未注册，请先注册");
                }));

        assertEquals(ErrorCode.PATIENT_NOT_FOUND.getCode(), ex.getCode());
        verify(stringRedisTemplate, never()).execute(
                any(RedisScript.class),
                eq(Collections.singletonList(RedisContents.SMS_SEND_DAILY_LIMIT_KEY + phone)),
                any()
        );
        verify(stringRedisTemplate, never()).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendCode_rejectsWhenCooldownActive() {
        String phone = "13800138000";
        when(stringRedisTemplate.hasKey(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.sendCode(phone, SmsCodeScene.REGISTER, "127.0.0.1"));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS.getCode(), ex.getCode());
        verify(stringRedisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
        verify(stringRedisTemplate, never()).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendCode_rejectsWhenIpRateLimitExceeded() {
        String phone = "13800138000";
        String ip = "10.0.0.8";
        when(stringRedisTemplate.hasKey(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone)).thenReturn(false);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(11L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.sendCode(phone, SmsCodeScene.LOGIN, ip));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS.getCode(), ex.getCode());
        verify(stringRedisTemplate, never()).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendCode_rejectsWhenPhoneDailyLimitExceeded() {
        String phone = "13800138000";
        String ip = "10.0.0.8";
        when(stringRedisTemplate.hasKey(RedisContents.LOGIN_CODE_COOL_DOWN_KEY + phone)).thenReturn(false);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_SEND_DAILY_LIMIT_KEY + phone)), eq("86400")))
                .thenReturn(11L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.sendCode(phone, SmsCodeScene.REGISTER, ip));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS.getCode(), ex.getCode());
        verify(stringRedisTemplate, never()).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_usesSceneScopedKeysAndSucceedsWhenLuaReturnsOk() {
        String phone = "13800138000";
        String ip = "127.0.0.1";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone)), eq("900")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(
                any(RedisScript.class),
                eq(Arrays.asList(
                        RedisContents.LOGIN_CODE_KEY + "login:" + phone,
                        RedisContents.SMS_VERIFY_FAIL_KEY + "login:" + phone
                )),
                eq("123456"), eq("5"), eq("300")
        )).thenReturn(1L);

        assertDoesNotThrow(() -> smsCodeService.verifyCode(phone, " 123456 ", SmsCodeScene.LOGIN, ip));
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_rejectsWhenWrongOrExpired() {
        String phone = "13800138000";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone)), eq("900")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(
                any(RedisScript.class),
                eq(Arrays.asList(
                        RedisContents.LOGIN_CODE_KEY + "register:" + phone,
                        RedisContents.SMS_VERIFY_FAIL_KEY + "register:" + phone
                )),
                eq("111111"), eq("5"), eq("300")
        )).thenReturn(-1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.verifyCode(phone, "111111", SmsCodeScene.REGISTER, null));
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getCode(), ex.getCode());
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getMessage(), ex.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_rejectsWithInvalidatedMessageWhenAttemptsExceeded() {
        String phone = "13800138000";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone)), eq("900")))
                .thenReturn(5L);
        when(stringRedisTemplate.execute(
                any(RedisScript.class),
                eq(Arrays.asList(
                        RedisContents.LOGIN_CODE_KEY + "login:" + phone,
                        RedisContents.SMS_VERIFY_FAIL_KEY + "login:" + phone
                )),
                eq("111111"), eq("5"), eq("300")
        )).thenReturn(-2L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.verifyCode(phone, "111111", SmsCodeScene.LOGIN, null));
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("已失效"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_rejectsWhenIpRateLimitExceeded() {
        String phone = "13800138000";
        String ip = "192.168.1.10";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_IP_LIMIT_KEY + ip)), eq("60")))
                .thenReturn(21L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.verifyCode(phone, "123456", SmsCodeScene.LOGIN, ip));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS.getCode(), ex.getCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_rejectsWhenPhoneRateLimitExceeded() {
        String phone = "13800138000";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone)), eq("900")))
                .thenReturn(11L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> smsCodeService.verifyCode(phone, "123456", SmsCodeScene.LOGIN, null));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS.getCode(), ex.getCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void verifyCode_isolatesResetPasswordSceneKey() {
        String phone = "13800138000";
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList(RedisContents.SMS_VERIFY_PHONE_LIMIT_KEY + phone)), eq("900")))
                .thenReturn(1L);
        when(stringRedisTemplate.execute(
                any(RedisScript.class),
                eq(Arrays.asList(
                        RedisContents.LOGIN_CODE_KEY + "reset_password:" + phone,
                        RedisContents.SMS_VERIFY_FAIL_KEY + "reset_password:" + phone
                )),
                eq("654321"), eq("5"), eq("300")
        )).thenReturn(1L);

        assertDoesNotThrow(() -> smsCodeService.verifyCode(phone, "654321", SmsCodeScene.RESET_PASSWORD, null));
    }
}
