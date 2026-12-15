package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.ScheduleCacheService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 公共排班与余号统一 Redis 缓存服务实现（动静分离：静态排班 Cache-Aside + 动态余号 MGET 实时拼装）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleCacheServiceImpl implements ScheduleCacheService {

    private static final Duration DATA_TTL = Duration.ofMinutes(2);
    private static final int DATA_JITTER_SECONDS = 30;
    private static final Duration EMPTY_TTL = Duration.ofSeconds(30);
    private static final int EMPTY_JITTER_SECONDS = 15;
    private static final TypeReference<List<Schedule>> SCHEDULE_LIST_TYPE = new TypeReference<>() {};

    private final ScheduleMapper scheduleMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public List<Schedule> getSchedulesByDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
            return Collections.emptyList();
        }

        List<LocalDate> dates = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            dates.add(d);
            keys.add(dateKey(d));
        }

        Map<LocalDate, List<Schedule>> resolved = new HashMap<>(dates.size());
        List<LocalDate> missedDates = new ArrayList<>();

        List<String> cachedValues = null;
        try {
            cachedValues = stringRedisTemplate.opsForValue().multiGet(keys);
        } catch (Exception e) {
            log.warn("批量读取按日排班 Redis 缓存失败，将降级查询数据库: start={}, end={}, err={}",
                    startDate, endDate, e.getMessage());
        }

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            String json = (cachedValues != null && i < cachedValues.size()) ? cachedValues.get(i) : null;
            if (json != null && !json.isBlank()) {
                try {
                    resolved.put(date, objectMapper.readValue(json, SCHEDULE_LIST_TYPE));
                    continue;
                } catch (Exception e) {
                    log.warn("反序列化按日排班缓存失败，将回源数据库: date={}, err={}", date, e.getMessage());
                }
            }
            missedDates.add(date);
        }

        if (!missedDates.isEmpty()) {
            List<Schedule> dbRows = scheduleMapper.selectList(
                    new LambdaQueryWrapper<Schedule>()
                            .in(Schedule::getScheduleDate, missedDates)
                            .orderByAsc(Schedule::getScheduleDate)
                            .orderByAsc(Schedule::getPeriod));

            Map<LocalDate, List<Schedule>> grouped = new HashMap<>();
            for (Schedule s : dbRows) {
                if (s.getScheduleDate() != null) {
                    grouped.computeIfAbsent(s.getScheduleDate(), k -> new ArrayList<>()).add(s);
                }
            }

            for (LocalDate missed : missedDates) {
                List<Schedule> dayList = grouped.getOrDefault(missed, Collections.emptyList());
                resolved.put(missed, dayList);
                writeCacheSafely(dateKey(missed), dayList);
            }
        }

        List<Schedule> result = new ArrayList<>();
        for (LocalDate d : dates) {
            List<Schedule> dayList = resolved.get(d);
            if (dayList != null && !dayList.isEmpty()) {
                result.addAll(dayList);
            }
        }
        overlayRealtimeStock(result);
        return result;
    }

    @Override
    public List<Schedule> getDoctorMonthSchedules(Long doctorId, YearMonth ym) {
        if (doctorId == null || ym == null) {
            return Collections.emptyList();
        }
        String key = doctorMonthKey(doctorId, ym);
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (json != null && !json.isBlank()) {
                List<Schedule> cached = objectMapper.readValue(json, SCHEDULE_LIST_TYPE);
                overlayRealtimeStock(cached);
                return cached;
            }
        } catch (Exception e) {
            log.warn("读取医生月排班 Redis 缓存失败，将降级查询数据库: doctorId={}, month={}, err={}",
                    doctorId, ym, e.getMessage());
        }

        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        List<Schedule> schedules = scheduleMapper.selectList(
                new LambdaQueryWrapper<Schedule>()
                        .eq(Schedule::getDoctorId, doctorId)
                        .ge(Schedule::getScheduleDate, start)
                        .le(Schedule::getScheduleDate, end)
                        .orderByAsc(Schedule::getScheduleDate)
                        .orderByAsc(Schedule::getPeriod));

        writeCacheSafely(key, schedules);
        overlayRealtimeStock(schedules);
        return schedules;
    }

    @Override
    public void evict(Long doctorId, LocalDate scheduleDate) {
        Set<String> keys = new LinkedHashSet<>();
        collectKeys(keys, doctorId, scheduleDate);
        evictKeys(keys);
    }

    @Override
    public void evictDatesForDoctor(Long doctorId, Collection<LocalDate> dates) {
        if (dates == null || dates.isEmpty()) return;
        Set<String> keys = new LinkedHashSet<>();
        for (LocalDate d : dates) {
            collectKeys(keys, doctorId, d);
        }
        evictKeys(keys);
    }

    @Override
    public void evictBatch(Collection<Schedule> schedules) {
        if (schedules == null || schedules.isEmpty()) return;
        Set<String> keys = new LinkedHashSet<>();
        for (Schedule s : schedules) {
            if (s != null) {
                collectKeys(keys, s.getDoctorId(), s.getScheduleDate());
            }
        }
        evictKeys(keys);
    }

    private String dateKey(LocalDate date) {
        return RedisContents.SCHEDULE_DATE_PREFIX + date;
    }

    private String doctorMonthKey(Long doctorId, YearMonth ym) {
        return RedisContents.SCHEDULE_DOCTOR_MONTH_PREFIX + doctorId + ":" + ym;
    }

    private void collectKeys(Set<String> keys, Long doctorId, LocalDate scheduleDate) {
        if (scheduleDate == null) return;
        keys.add(dateKey(scheduleDate));
        if (doctorId != null) {
            keys.add(doctorMonthKey(doctorId, YearMonth.from(scheduleDate)));
        }
    }

    private void evictKeys(Set<String> keys) {
        if (keys.isEmpty()) return;
        Set<String> snapshot = Set.copyOf(keys);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteKeysSafely(snapshot);
                }
            });
        } else {
            deleteKeysSafely(snapshot);
        }
    }

    private void deleteKeysSafely(Collection<String> keys) {
        try {
            stringRedisTemplate.delete(keys);
        } catch (Exception e) {
            log.warn("清理排班 Redis 缓存失败: keys={}, err={}", keys, e.getMessage());
        }
    }

    private void overlayRealtimeStock(List<Schedule> schedules) {
        if (schedules == null || schedules.isEmpty()) {
            return;
        }
        List<Schedule> targets = new ArrayList<>();
        List<String> stockKeys = new ArrayList<>();
        for (Schedule s : schedules) {
            if (s != null && s.getId() != null && Integer.valueOf(1).equals(s.getStatus()) && s.getMaxPatients() != null) {
                targets.add(s);
                stockKeys.add(RedisContents.APPOINTMENT_STOCK_PREFIX + s.getId());
            }
        }
        if (targets.isEmpty()) {
            return;
        }
        List<String> stockValues;
        try {
            stockValues = stringRedisTemplate.opsForValue().multiGet(stockKeys);
        } catch (Exception e) {
            log.debug("批量读取 Redis 实时余号失败，回退使用静态排班快照: size={}, err={}", targets.size(), e.getMessage());
            return;
        }
        if (stockValues == null || stockValues.isEmpty()) {
            return;
        }
        for (int i = 0; i < targets.size() && i < stockValues.size(); i++) {
            String raw = stockValues.get(i);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            try {
                int remaining = Integer.parseInt(raw.trim());
                Schedule s = targets.get(i);
                int maxPatients = s.getMaxPatients();
                int reserved = Math.max(0, Math.min(maxPatients, maxPatients - remaining));
                s.setReservedCount(reserved);
            } catch (NumberFormatException ignored) {
                // 忽略异常值，保留静态快照
            }
        }
    }

    private void writeCacheSafely(String key, List<Schedule> schedules) {
        try {
            List<Schedule> safeList = schedules == null ? Collections.emptyList() : schedules;
            Duration ttl = safeList.isEmpty()
                    ? EMPTY_TTL.plusSeconds(ThreadLocalRandom.current().nextInt(EMPTY_JITTER_SECONDS + 1))
                    : DATA_TTL.plusSeconds(ThreadLocalRandom.current().nextInt(DATA_JITTER_SECONDS + 1));
            stringRedisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(safeList), ttl);
        } catch (Exception e) {
            log.warn("写入排班 Redis 缓存失败: key={}, err={}", key, e.getMessage());
        }
    }
}
