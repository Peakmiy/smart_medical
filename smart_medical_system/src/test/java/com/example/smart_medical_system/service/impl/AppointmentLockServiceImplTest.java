package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.service.AppointmentLockService.LockHandle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentLockServiceImplTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private AppointmentLockServiceImpl lockService;

    @BeforeEach
    void setUp() {
        AppointmentProperties props = new AppointmentProperties();
        props.setCreateLockTtlSeconds(10);
        lockService = new AppointmentLockServiceImpl(redisTemplate, props);
    }

    @Test
    void tryLockCreate_acquiresAndUnlocksViaLuaScript() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq("lock:appt:create:9:50"), anyString(), eq(Duration.ofSeconds(10))))
                .thenReturn(true);
        when(redisTemplate.execute(any(RedisScript.class), eq(Collections.singletonList("lock:appt:create:9:50")), anyString()))
                .thenAnswer(inv -> {
                    RedisScript<?> script = inv.getArgument(0);
                    assertTrue(script.getScriptAsString().contains("redis.call('GET', KEYS[1]) == ARGV[1]"));
                    assertTrue(script.getScriptAsString().contains("redis.call('DEL', KEYS[1])"));
                    return 1L;
                });

        LockHandle handle = lockService.tryLockCreate(9L, 50L);

        assertTrue(handle.acquired());
        assertEquals("lock:appt:create:9:50", handle.key());
        assertNotNull(handle.token());

        lockService.unlock(handle);
        verify(redisTemplate).execute(any(RedisScript.class), eq(Collections.singletonList("lock:appt:create:9:50")), eq(handle.token()));
    }

    @Test
    void tryLockCreate_returnsBusyWhenAlreadyLocked() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq("lock:appt:create:9:50"), anyString(), any(Duration.class)))
                .thenReturn(false);

        LockHandle handle = lockService.tryLockCreate(9L, 50L);

        assertFalse(handle.acquired());
        assertNull(handle.key());
        assertNull(handle.token());
    }

    @Test
    void tryLockCreate_degradesGracefullyWhenRedisDown() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RuntimeException("Redis down"));

        LockHandle handle = lockService.tryLockCreate(9L, 50L);

        assertTrue(handle.acquired());
        assertNull(handle.token());

        // 降级句柄解锁为空操作，不触发 Redis 调用
        lockService.unlock(handle);
        verify(redisTemplate, never()).execute(any(), anyList(), any());
    }
}
