package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AppointmentProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentDelayQueueServiceImplTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ZSetOperations<String, String> zSetOps;

    private AppointmentDelayQueueServiceImpl delayQueueService;

    @BeforeEach
    void setUp() {
        AppointmentProperties props = new AppointmentProperties();
        props.setDelayQueueKey("appointment:unpaid:delay");
        delayQueueService = new AppointmentDelayQueueServiceImpl(redisTemplate, props);
    }

    @Test
    void enqueueAndRemove_operateOnConfiguredZSetKey() {
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);

        delayQueueService.enqueue(201L, LocalDateTime.now().plusMinutes(15));
        delayQueueService.remove(201L);

        verify(zSetOps).add(eq("appointment:unpaid:delay"), eq("201"), anyDouble());
        verify(zSetOps).remove("appointment:unpaid:delay", "201");
    }

    @Test
    void pollExpired_parsesIdsReturnedByLuaScript() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenAnswer(inv -> {
                    RedisScript<?> script = inv.getArgument(0);
                    assertTrue(script.getScriptAsString().contains("ZRANGEBYSCORE"));
                    assertTrue(script.getScriptAsString().contains("ZREM"));
                    return List.of("101", "102", "bad");
                });

        List<Long> ids = delayQueueService.pollExpired(50);

        assertEquals(List.of(101L, 102L), ids);
    }

    @Test
    void pollExpired_returnsEmptyListGracefullyWhenRedisDown() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenThrow(new RuntimeException("Redis connection refused"));

        List<Long> ids = delayQueueService.pollExpired(50);

        assertTrue(ids.isEmpty());
    }
}
