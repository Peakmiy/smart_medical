package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.service.AppointmentLockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentLockServiceImpl implements AppointmentLockService {

    private static final String LOCK_KEY_PREFIX = "lock:appt:create:";
    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>();

    static {
        RELEASE_LOCK_SCRIPT.setLocation(new ClassPathResource("lua/release_lock.lua"));
        RELEASE_LOCK_SCRIPT.setResultType(Long.class);
    }

    private final StringRedisTemplate redisTemplate;
    private final AppointmentProperties appointmentProperties;

    @Override
    public LockHandle tryLockCreate(Long patientId, Long scheduleId) {
        if (patientId == null || scheduleId == null) {
            return LockHandle.degraded();
        }
        String key = LOCK_KEY_PREFIX + patientId + ":" + scheduleId;
        String token = UUID.randomUUID().toString();
        Duration ttl = Duration.ofSeconds(appointmentProperties.getEffectiveCreateLockTtlSeconds());
        try {
            Boolean ok = redisTemplate.opsForValue().setIfAbsent(key, token, ttl);
            if (Boolean.TRUE.equals(ok)) {
                return LockHandle.acquired(key, token);
            }
            return LockHandle.busy();
        } catch (Exception e) {
            // Redis 不可用时降级放行，交给数据库唯一索引兜底
            log.warn("Acquire appointment create lock failed, fallback to DB unique index | key={} | err={}",
                    key, e.getMessage());
            return LockHandle.degraded();
        }
    }

    @Override
    public void unlock(LockHandle handle) {
        if (handle == null || handle.key() == null || handle.token() == null) {
            return;
        }
        try {
            redisTemplate.execute(
                    RELEASE_LOCK_SCRIPT,
                    Collections.singletonList(handle.key()),
                    handle.token());
        } catch (Exception e) {
            log.debug("Release appointment create lock failed (will auto-expire via TTL) | key={} | err={}",
                    handle.key(), e.getMessage());
        }
    }
}
