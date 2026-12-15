package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleCacheServiceImplTest {

    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private ScheduleCacheServiceImpl cacheService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Schedule.class);
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        cacheService = new ScheduleCacheServiceImpl(scheduleMapper, stringRedisTemplate, objectMapper);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void getSchedulesByDateRange_fullHitSkipsDatabase() throws Exception {
        LocalDate d1 = LocalDate.of(2026, 12, 12);
        Schedule s1 = schedule(1L, 10L, d1, "AM", 20, 4, 1);
        String json = objectMapper.writeValueAsString(List.of(s1));

        when(valueOps.multiGet(List.of("schedule:date:2026-12-12"))).thenReturn(List.of(json));

        List<Schedule> result = cacheService.getSchedulesByDateRange(d1, d1);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals(4, result.get(0).getReservedCount());
        verify(scheduleMapper, never()).selectList(any());
    }

    @Test
    void getSchedulesByDateRange_partialMissQueriesDbAndCachesEmptyDateForAntiPenetration() throws Exception {
        LocalDate d1 = LocalDate.of(2026, 12, 12);
        LocalDate d2 = LocalDate.of(2026, 12, 13);
        LocalDate d3 = LocalDate.of(2026, 12, 14);
        Schedule s1 = schedule(1L, 10L, d1, "AM", 20, 2, 1);
        Schedule s2 = schedule(2L, 11L, d2, "PM", 20, 5, 1);

        // d1 命中，d2 和 d3 未命中；DB 中只有 d2 有排班，d3 为空
        when(valueOps.multiGet(List.of(
                "schedule:date:2026-12-12",
                "schedule:date:2026-12-13",
                "schedule:date:2026-12-14"
        ))).thenReturn(Arrays.asList(objectMapper.writeValueAsString(List.of(s1)), null, null));
        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(s2));

        List<Schedule> result = cacheService.getSchedulesByDateRange(d1, d3);

        assertEquals(2, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals(2L, result.get(1).getId());

        // d2 非空 TTL 应落在 120~150s
        ArgumentCaptor<Duration> d2Ttl = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq("schedule:date:2026-12-13"), anyString(), d2Ttl.capture());
        assertTrue(d2Ttl.getValue().getSeconds() >= 120 && d2Ttl.getValue().getSeconds() <= 150);

        // d3 空列表缓存防穿透，TTL 应落在 30~45s
        ArgumentCaptor<Duration> d3Ttl = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq("schedule:date:2026-12-14"), eq("[]"), d3Ttl.capture());
        assertTrue(d3Ttl.getValue().getSeconds() >= 30 && d3Ttl.getValue().getSeconds() <= 45);
    }

    @Test
    void getSchedulesByDateRange_degradesGracefullyWhenRedisThrows() {
        LocalDate d1 = LocalDate.of(2026, 12, 12);
        Schedule s1 = schedule(1L, 10L, d1, "AM", 20, 3, 1);

        when(valueOps.multiGet(anyList())).thenThrow(new RuntimeException("Redis down"));
        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(s1));
        doThrow(new RuntimeException("Redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        List<Schedule> result = cacheService.getSchedulesByDateRange(d1, d1);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
    }

    @Test
    void getDoctorMonthSchedules_missQueriesDbAndBackfillsCache() {
        YearMonth ym = YearMonth.of(2026, 12);
        Schedule s1 = schedule(10L, 7L, LocalDate.of(2026, 12, 15), "AM", 20, 6, 1);

        when(valueOps.get("schedule:doctor:7:2026-12")).thenReturn(null);
        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(s1));

        List<Schedule> result = cacheService.getDoctorMonthSchedules(7L, ym);

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).getId());
        verify(valueOps).set(eq("schedule:doctor:7:2026-12"), anyString(), any(Duration.class));
    }

    @Test
    void getSchedulesByDateRange_overlaysRealtimeStockFromRedisAndPreservesColdSchedule() throws Exception {
        LocalDate d1 = LocalDate.of(2026, 12, 12);
        Schedule hot = schedule(1L, 10L, d1, "AM", 20, 4, 1);
        Schedule cold = schedule(2L, 11L, d1, "PM", 20, 6, 1);
        String json = objectMapper.writeValueAsString(List.of(hot, cold));

        when(valueOps.multiGet(List.of("schedule:date:2026-12-12"))).thenReturn(List.of(json));
        // 热排班剩余 11（已预约 20 - 11 = 9），冷排班未预热返回 null（保持静态快照 6）
        when(valueOps.multiGet(List.of("appt:stock:1", "appt:stock:2")))
                .thenReturn(Arrays.asList("11", null));

        List<Schedule> result = cacheService.getSchedulesByDateRange(d1, d1);

        assertEquals(2, result.size());
        assertEquals(9, result.get(0).getReservedCount());
        assertEquals(6, result.get(1).getReservedCount());
    }

    @Test
    void getDoctorMonthSchedules_overlaysRealtimeStockOnCacheHit() throws Exception {
        YearMonth ym = YearMonth.of(2026, 12);
        Schedule hot = schedule(10L, 7L, LocalDate.of(2026, 12, 15), "AM", 20, 2, 1);
        when(valueOps.get("schedule:doctor:7:2026-12"))
                .thenReturn(objectMapper.writeValueAsString(List.of(hot)));
        when(valueOps.multiGet(List.of("appt:stock:10"))).thenReturn(List.of("0"));

        List<Schedule> result = cacheService.getDoctorMonthSchedules(7L, ym);

        assertEquals(1, result.size());
        assertEquals(20, result.get(0).getReservedCount());
        verify(scheduleMapper, never()).selectList(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void evict_outsideTransactionDeletesBothKeysImmediately() {
        cacheService.evict(7L, LocalDate.of(2026, 12, 12));

        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(stringRedisTemplate).delete(captor.capture());
        assertEquals(
                Set.of("schedule:date:2026-12-12", "schedule:doctor:7:2026-12"),
                Set.copyOf(captor.getValue())
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void evict_insideTransactionDefersDeletionUntilAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        cacheService.evict(7L, LocalDate.of(2026, 12, 12));

        // 事务未提交前不应删除缓存
        verify(stringRedisTemplate, never()).delete(anyCollection());

        // 模拟事务提交触发 afterCommit
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(stringRedisTemplate, times(1)).delete(captor.capture());
        assertEquals(
                Set.of("schedule:date:2026-12-12", "schedule:doctor:7:2026-12"),
                Set.copyOf(captor.getValue())
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void evictBatch_deduplicatesKeysAcrossSameMonthAndDate() {
        Schedule s1 = schedule(1L, 7L, LocalDate.of(2026, 12, 12), "AM", 20, 0, 1);
        Schedule s2 = schedule(2L, 7L, LocalDate.of(2026, 12, 12), "PM", 20, 0, 1);
        Schedule s3 = schedule(3L, 7L, LocalDate.of(2026, 12, 13), "AM", 20, 0, 1);

        cacheService.evictBatch(List.of(s1, s2, s3));

        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(stringRedisTemplate, times(1)).delete(captor.capture());
        assertEquals(
                Set.of(
                        "schedule:date:2026-12-12",
                        "schedule:date:2026-12-13",
                        "schedule:doctor:7:2026-12"
                ),
                Set.copyOf(captor.getValue())
        );
    }

    private Schedule schedule(Long id, Long doctorId, LocalDate date, String period, int maxP, int resP, int status) {
        Schedule s = new Schedule();
        s.setId(id);
        s.setDoctorId(doctorId);
        s.setScheduleDate(date);
        s.setPeriod(period);
        s.setMaxPatients(maxP);
        s.setReservedCount(resP);
        s.setStatus(status);
        return s;
    }
}
