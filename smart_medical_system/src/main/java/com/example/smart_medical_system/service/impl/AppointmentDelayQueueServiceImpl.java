package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentDelayQueueServiceImpl implements AppointmentDelayQueueService {

    /**
     * 原子拉取并移除已到期的预约 ID，避免并发轮询重复消费同一订单。
     */
    private static final DefaultRedisScript<List> POP_EXPIRED_SCRIPT = new DefaultRedisScript<>();

    static {
        POP_EXPIRED_SCRIPT.setLocation(new ClassPathResource("lua/appointment_delay_pop.lua"));
        POP_EXPIRED_SCRIPT.setResultType(List.class);
    }

    private final StringRedisTemplate redisTemplate;
    private final AppointmentProperties appointmentProperties;

    @Override
    public void enqueue(Long appointmentId, LocalDateTime expireAt) {
        if (appointmentId == null || expireAt == null) {
            return;
        }
        double score = expireAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        runAfterCommit(() -> {
            try {
                redisTemplate.opsForZSet().add(
                        appointmentProperties.getDelayQueueKey(),
                        String.valueOf(appointmentId),
                        score);
            } catch (Exception e) {
                log.warn("Enqueue appointment delay queue failed (DB fallback will handle) | appointmentId={} | err={}",
                        appointmentId, e.getMessage());
            }
        });
    }

    @Override
    public void remove(Long appointmentId) {
        if (appointmentId == null) {
            return;
        }
        runAfterCommit(() -> {
            try {
                redisTemplate.opsForZSet().remove(
                        appointmentProperties.getDelayQueueKey(),
                        String.valueOf(appointmentId));
            } catch (Exception e) {
                log.debug("Remove appointment from delay queue failed | appointmentId={} | err={}",
                        appointmentId, e.getMessage());
            }
        });
    }

    @Override
    public List<Long> pollExpired(int batchSize) {
        int limit = Math.max(1, batchSize);
        long nowMillis = System.currentTimeMillis();
        try {
            List<?> raw = redisTemplate.execute(
                    POP_EXPIRED_SCRIPT,
                    Collections.singletonList(appointmentProperties.getDelayQueueKey()),
                    String.valueOf(nowMillis),
                    String.valueOf(limit));
            if (raw == null || raw.isEmpty()) {
                return Collections.emptyList();
            }
            List<Long> ids = new ArrayList<>(raw.size());
            for (Object item : raw) {
                if (item == null) continue;
                try {
                    ids.add(Long.parseLong(String.valueOf(item)));
                } catch (NumberFormatException ignored) {
                    // ignore malformed member
                }
            }
            return ids;
        } catch (Exception e) {
            log.warn("Poll expired appointments from Redis ZSet failed (DB fallback active) | err={}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
