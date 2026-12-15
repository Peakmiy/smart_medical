package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentStockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentStockServiceImpl implements AppointmentStockService {

    private static final long RESULT_SUCCESS = 1L;
    private static final long RESULT_OUT_OF_STOCK = -1L;
    private static final long RESULT_ALREADY_BOOKED = -2L;
    private static final long RESULT_NOT_LOADED = -3L;

    private static final int INIT_WAIT_RETRIES = 3;
    private static final long INIT_WAIT_MILLIS = 25L;

    private static final DefaultRedisScript<Long> PRE_DEDUCT_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> ROLLBACK_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>();

    static {
        PRE_DEDUCT_SCRIPT.setLocation(new ClassPathResource("lua/appointment_stock_prededuct.lua"));
        PRE_DEDUCT_SCRIPT.setResultType(Long.class);

        ROLLBACK_SCRIPT.setLocation(new ClassPathResource("lua/appointment_stock_rollback.lua"));
        ROLLBACK_SCRIPT.setResultType(Long.class);

        RELEASE_LOCK_SCRIPT.setLocation(new ClassPathResource("lua/release_lock.lua"));
        RELEASE_LOCK_SCRIPT.setResultType(Long.class);
    }

    private final StringRedisTemplate redisTemplate;
    private final ScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final AppointmentMapper appointmentMapper;
    private final AppointmentProperties appointmentProperties;

    @Override
    public PreDeductStatus tryPreDeduct(Long patientId, Long scheduleId) {
        if (!appointmentProperties.isStockPreDeductEnabled() || patientId == null || scheduleId == null) {
            return PreDeductStatus.DEGRADED;
        }
        try {
            Long code = executePreDeductLua(patientId, scheduleId);
            if (code == null) {
                return PreDeductStatus.DEGRADED;
            }
            if (code == RESULT_NOT_LOADED) {
                boolean warmed = warmUpScheduleForCreate(scheduleId);
                if (!warmed) {
                    return PreDeductStatus.DEGRADED;
                }
                code = executePreDeductLua(patientId, scheduleId);
                if (code == null || code == RESULT_NOT_LOADED) {
                    return PreDeductStatus.DEGRADED;
                }
            }
            return mapPreDeductCode(code);
        } catch (BusinessException e) {
            // 排班不存在/已停诊/已过期/医生不可用等明确业务校验失败，直接透传
            throw e;
        } catch (Exception e) {
            log.warn("Redis stock pre-deduct failed, fallback to DB path | patientId={} | scheduleId={} | err={}",
                    patientId, scheduleId, e.getMessage());
            return PreDeductStatus.DEGRADED;
        }
    }

    @Override
    public boolean rollbackStock(Long scheduleId, Long patientId, boolean removeBooked) {
        if (scheduleId == null) {
            return false;
        }
        try {
            Long res = redisTemplate.execute(
                    ROLLBACK_SCRIPT,
                    Arrays.asList(stockKey(scheduleId), bookedKey(scheduleId)),
                    patientId == null ? "" : String.valueOf(patientId),
                    removeBooked ? "1" : "0");
            return res != null && res == 1L;
        } catch (Exception e) {
            log.warn("Redis stock rollback failed | scheduleId={} | patientId={} | removeBooked={} | err={}",
                    scheduleId, patientId, removeBooked, e.getMessage());
            return false;
        }
    }

    @Override
    public void releaseAfterCommit(Long scheduleId, Long patientId, Runnable onColdOrFailed) {
        if (scheduleId == null) {
            return;
        }
        runAfterCommit(() -> {
            boolean rolledBack = rollbackStock(scheduleId, patientId, true);
            if (!rolledBack && onColdOrFailed != null) {
                try {
                    onColdOrFailed.run();
                } catch (Exception e) {
                    log.warn("Cold schedule fallback action failed after release | scheduleId={} | err={}",
                            scheduleId, e.getMessage());
                }
            }
        });
    }

    @Override
    public boolean syncSchedule(Long scheduleId) {
        if (scheduleId == null) {
            return false;
        }
        String lockKey = initLockKey(scheduleId);
        String token = UUID.randomUUID().toString();
        Duration lockTtl = Duration.ofSeconds(appointmentProperties.getEffectiveStockInitLockTtlSeconds());
        boolean locked = false;
        try {
            locked = Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(lockKey, token, lockTtl));
            Schedule schedule = scheduleMapper.selectById(scheduleId);
            if (!isScheduleBookable(schedule)) {
                deleteScheduleKeys(scheduleId);
                return false;
            }
            writeScheduleStockFromDb(schedule);
            return true;
        } catch (Exception e) {
            log.warn("Sync schedule stock to Redis failed | scheduleId={} | err={}", scheduleId, e.getMessage());
            return false;
        } finally {
            if (locked) {
                releaseInitLock(lockKey, token);
            }
        }
    }

    @Override
    public void syncAfterCommit(Long scheduleId) {
        if (scheduleId == null) {
            return;
        }
        runAfterCommit(() -> syncSchedule(scheduleId));
    }

    @Override
    public void evictAfterCommit(Long scheduleId) {
        if (scheduleId == null) {
            return;
        }
        runAfterCommit(() -> deleteScheduleKeys(scheduleId));
    }

    @Override
    public void evictBatchAfterCommit(Collection<Long> scheduleIds) {
        if (scheduleIds == null || scheduleIds.isEmpty()) {
            return;
        }
        Set<Long> snapshot = new LinkedHashSet<>();
        for (Long id : scheduleIds) {
            if (id != null) {
                snapshot.add(id);
            }
        }
        if (snapshot.isEmpty()) {
            return;
        }
        runAfterCommit(() -> {
            List<String> keys = new ArrayList<>(snapshot.size() * 2);
            for (Long id : snapshot) {
                keys.add(stockKey(id));
                keys.add(bookedKey(id));
            }
            try {
                redisTemplate.delete(keys);
            } catch (Exception e) {
                log.warn("Batch evict schedule stock keys failed | scheduleIds={} | err={}", snapshot, e.getMessage());
            }
        });
    }

    @Override
    public int reconcileLoadedSchedules() {
        if (!appointmentProperties.isStockPreDeductEnabled()) {
            return 0;
        }
        List<Schedule> activeSchedules = queryActiveFutureSchedules();
        if (activeSchedules.isEmpty()) {
            return 0;
        }
        List<String> stockKeys = new ArrayList<>(activeSchedules.size());
        for (Schedule s : activeSchedules) {
            stockKeys.add(stockKey(s.getId()));
        }
        List<String> cachedValues;
        try {
            cachedValues = redisTemplate.opsForValue().multiGet(stockKeys);
        } catch (Exception e) {
            log.warn("Reconcile loaded schedules failed on Redis multiGet | err={}", e.getMessage());
            return 0;
        }
        if (cachedValues == null || cachedValues.isEmpty()) {
            return 0;
        }

        int fixedCount = 0;
        for (int i = 0; i < activeSchedules.size() && i < cachedValues.size(); i++) {
            String rawStock = cachedValues.get(i);
            if (rawStock == null) {
                // 冷排班未加载到 Redis，跳过，不制造冗余热点键
                continue;
            }
            Schedule schedule = activeSchedules.get(i);
            int expectedRemaining = computeRemaining(schedule);
            Integer currentStock = parseIntegerSafely(rawStock);
            if (currentStock == null || currentStock != expectedRemaining) {
                log.warn("Detected Redis stock drift, reconciling from DB | scheduleId={} | redisStock={} | dbRemaining={}",
                        schedule.getId(), rawStock, expectedRemaining);
                if (syncSchedule(schedule.getId())) {
                    fixedCount++;
                }
            }
        }
        return fixedCount;
    }

    @Override
    public int syncAllActiveSchedules() {
        List<Schedule> activeSchedules = queryActiveFutureSchedules();
        if (activeSchedules.isEmpty()) {
            return 0;
        }
        int synced = 0;
        for (Schedule schedule : activeSchedules) {
            if (syncSchedule(schedule.getId())) {
                synced++;
            }
        }
        return synced;
    }

    private Long executePreDeductLua(Long patientId, Long scheduleId) {
        long fallbackTtlSeconds = Duration.ofHours(appointmentProperties.getEffectiveStockTtlHours()).getSeconds();
        return redisTemplate.execute(
                PRE_DEDUCT_SCRIPT,
                Arrays.asList(stockKey(scheduleId), bookedKey(scheduleId)),
                String.valueOf(patientId),
                String.valueOf(fallbackTtlSeconds));
    }

    private boolean warmUpScheduleForCreate(Long scheduleId) {
        String sKey = stockKey(scheduleId);
        String lockKey = initLockKey(scheduleId);
        String token = UUID.randomUUID().toString();
        Duration lockTtl = Duration.ofSeconds(appointmentProperties.getEffectiveStockInitLockTtlSeconds());

        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey, token, lockTtl);
        if (!Boolean.TRUE.equals(acquired)) {
            return waitForWarmUp(sKey);
        }

        try {
            if (Boolean.TRUE.equals(redisTemplate.hasKey(sKey))) {
                return true;
            }
            Schedule schedule = scheduleMapper.selectById(scheduleId);
            if (schedule == null || !Integer.valueOf(1).equals(schedule.getStatus())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "号源不可用或已停诊");
            }
            if (schedule.getScheduleDate() != null && schedule.getScheduleDate().isBefore(LocalDate.now())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不能预约已过期的排班");
            }
            Doctor doctor = doctorMapper.selectById(schedule.getDoctorId());
            if (doctor == null || !Integer.valueOf(1).equals(doctor.getStatus())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "该医生当前不可预约");
            }
            writeScheduleStockFromDb(schedule);
            return true;
        } finally {
            releaseInitLock(lockKey, token);
        }
    }

    private boolean waitForWarmUp(String sKey) {
        for (int i = 0; i < INIT_WAIT_RETRIES; i++) {
            try {
                Thread.sleep(INIT_WAIT_MILLIS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            }
            if (Boolean.TRUE.equals(redisTemplate.hasKey(sKey))) {
                return true;
            }
        }
        return false;
    }

    private void writeScheduleStockFromDb(Schedule schedule) {
        Long scheduleId = schedule.getId();
        String sKey = stockKey(scheduleId);
        String bKey = bookedKey(scheduleId);
        Duration ttl = resolveStockTtl(schedule);

        List<Appointment> activeAppointments = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getScheduleId, scheduleId)
                        .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                        .select(Appointment::getPatientId));

        Set<String> bookedPatientIds = new LinkedHashSet<>();
        if (activeAppointments != null) {
            for (Appointment appt : activeAppointments) {
                if (appt != null && appt.getPatientId() != null) {
                    bookedPatientIds.add(String.valueOf(appt.getPatientId()));
                }
            }
        }

        int remaining = computeRemaining(schedule);

        // 先刷新已预约患者集合，最后写入 stockKey（stockKey 是预扣 Lua 脚本的预热哨兵，避免并发读到未同步完的 booked 集合）
        redisTemplate.delete(bKey);
        if (!bookedPatientIds.isEmpty()) {
            redisTemplate.opsForSet().add(bKey, bookedPatientIds.toArray(new String[0]));
            redisTemplate.expire(bKey, ttl);
        }
        redisTemplate.opsForValue().set(sKey, String.valueOf(remaining), ttl);
    }

    private void deleteScheduleKeys(Long scheduleId) {
        try {
            redisTemplate.delete(Arrays.asList(stockKey(scheduleId), bookedKey(scheduleId)));
        } catch (Exception e) {
            log.warn("Evict schedule stock keys failed | scheduleId={} | err={}", scheduleId, e.getMessage());
        }
    }

    private void releaseInitLock(String lockKey, String token) {
        try {
            redisTemplate.execute(RELEASE_LOCK_SCRIPT, Collections.singletonList(lockKey), token);
        } catch (Exception e) {
            log.debug("Release stock init lock failed | lockKey={} | err={}", lockKey, e.getMessage());
        }
    }

    private List<Schedule> queryActiveFutureSchedules() {
        List<Schedule> list = scheduleMapper.selectList(
                new LambdaQueryWrapper<Schedule>()
                        .eq(Schedule::getStatus, 1)
                        .ge(Schedule::getScheduleDate, LocalDate.now()));
        return list == null ? Collections.emptyList() : list;
    }

    private boolean isScheduleBookable(Schedule schedule) {
        if (schedule == null || schedule.getId() == null || !Integer.valueOf(1).equals(schedule.getStatus())) {
            return false;
        }
        return schedule.getScheduleDate() == null || !schedule.getScheduleDate().isBefore(LocalDate.now());
    }

    private int computeRemaining(Schedule schedule) {
        int maxPatients = schedule.getMaxPatients() == null ? 0 : schedule.getMaxPatients();
        int reserved = schedule.getReservedCount() == null ? 0 : schedule.getReservedCount();
        return Math.max(0, maxPatients - reserved);
    }

    private Duration resolveStockTtl(Schedule schedule) {
        Duration defaultTtl = Duration.ofHours(appointmentProperties.getEffectiveStockTtlHours());
        if (schedule == null || schedule.getScheduleDate() == null) {
            return defaultTtl;
        }
        LocalDateTime endOfNextDay = schedule.getScheduleDate().plusDays(1).atStartOfDay();
        long secondsUntilEnd = Duration.between(LocalDateTime.now(), endOfNextDay).getSeconds();
        long minSeconds = defaultTtl.getSeconds();
        long maxSeconds = Duration.ofDays(32).getSeconds();
        long effective = Math.max(minSeconds, Math.min(maxSeconds, secondsUntilEnd));
        return Duration.ofSeconds(Math.max(3600L, effective));
    }

    private PreDeductStatus mapPreDeductCode(long code) {
        if (code == RESULT_SUCCESS) {
            return PreDeductStatus.SUCCESS;
        }
        if (code == RESULT_OUT_OF_STOCK) {
            return PreDeductStatus.OUT_OF_STOCK;
        }
        if (code == RESULT_ALREADY_BOOKED) {
            return PreDeductStatus.ALREADY_BOOKED;
        }
        return PreDeductStatus.DEGRADED;
    }

    private Integer parseIntegerSafely(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return null;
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

    public static String stockKey(Long scheduleId) {
        return RedisContents.APPOINTMENT_STOCK_PREFIX + Objects.requireNonNull(scheduleId);
    }

    public static String bookedKey(Long scheduleId) {
        return RedisContents.APPOINTMENT_BOOKED_PREFIX + Objects.requireNonNull(scheduleId);
    }

    public static String initLockKey(Long scheduleId) {
        return RedisContents.APPOINTMENT_STOCK_INIT_LOCK_PREFIX + Objects.requireNonNull(scheduleId);
    }
}
