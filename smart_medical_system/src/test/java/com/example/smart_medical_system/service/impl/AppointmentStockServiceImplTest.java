package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentStockService.PreDeductStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentStockServiceImplTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private SetOperations<String, String> setOps;
    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private AppointmentMapper appointmentMapper;

    private AppointmentProperties properties;
    private AppointmentStockServiceImpl stockService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
        TableInfoHelper.initTableInfo(assistant, Schedule.class);
        TableInfoHelper.initTableInfo(assistant, Doctor.class);
    }

    @BeforeEach
    void setUp() {
        properties = new AppointmentProperties();
        properties.setStockPreDeductEnabled(true);
        properties.setStockInitLockTtlSeconds(5);
        properties.setStockTtlHours(24);
        stockService = new AppointmentStockServiceImpl(
                redisTemplate, scheduleMapper, doctorMapper, appointmentMapper, properties);
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(redisTemplate.opsForSet()).thenReturn(setOps);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryPreDeduct_mapsLuaResultsDirectly() {
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:50", "appt:booked:50")), eq("9"), anyString()))
                .thenReturn(1L, -1L, -2L);

        assertEquals(PreDeductStatus.SUCCESS, stockService.tryPreDeduct(9L, 50L));
        assertEquals(PreDeductStatus.OUT_OF_STOCK, stockService.tryPreDeduct(9L, 50L));
        assertEquals(PreDeductStatus.ALREADY_BOOKED, stockService.tryPreDeduct(9L, 50L));
        verify(scheduleMapper, never()).selectById(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryPreDeduct_warmsUpColdScheduleWritesBookedBeforeStockAndRetries() {
        Schedule schedule = activeSchedule(50L, 7L, LocalDate.now().plusDays(1), 20, 2);
        Doctor doctor = new Doctor();
        doctor.setId(7L);
        doctor.setStatus(1);

        Appointment existing1 = new Appointment();
        existing1.setPatientId(101L);
        Appointment existing2 = new Appointment();
        existing2.setPatientId(102L);

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:50", "appt:booked:50")), eq("9"), anyString()))
                .thenReturn(-3L, 1L);
        when(valueOps.setIfAbsent(eq("lock:appt:stock:init:50"), anyString(), any(Duration.class)))
                .thenReturn(true);
        when(redisTemplate.hasKey("appt:stock:50")).thenReturn(false);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(existing1, existing2));

        PreDeductStatus status = stockService.tryPreDeduct(9L, 50L);

        assertEquals(PreDeductStatus.SUCCESS, status);

        // 严格验证写入顺序：先清理并写入 booked 集合，最后写入 stock 哨兵 key
        InOrder order = inOrder(redisTemplate, setOps, valueOps);
        order.verify(redisTemplate).delete("appt:booked:50");
        order.verify(setOps).add(eq("appt:booked:50"), eq("101"), eq("102"));
        order.verify(redisTemplate).expire(eq("appt:booked:50"), any(Duration.class));
        order.verify(valueOps).set(eq("appt:stock:50"), eq("18"), any(Duration.class));
        // 释放预热互斥锁
        verify(redisTemplate).execute(any(RedisScript.class), eq(Collections.singletonList("lock:appt:stock:init:50")), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryPreDeduct_propagatesBusinessExceptionWhenScheduleStoppedDuringWarmUp() {
        Schedule stopped = activeSchedule(51L, 7L, LocalDate.now().plusDays(1), 20, 0);
        stopped.setStatus(0);

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:51", "appt:booked:51")), eq("9"), anyString()))
                .thenReturn(-3L);
        when(valueOps.setIfAbsent(eq("lock:appt:stock:init:51"), anyString(), any(Duration.class)))
                .thenReturn(true);
        when(redisTemplate.hasKey("appt:stock:51")).thenReturn(false);
        when(scheduleMapper.selectById(51L)).thenReturn(stopped);

        BusinessException ex = assertThrows(BusinessException.class, () -> stockService.tryPreDeduct(9L, 51L));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(valueOps, never()).set(eq("appt:stock:51"), anyString(), any(Duration.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryPreDeduct_degradesWhenDisabledOrRedisThrows() {
        properties.setStockPreDeductEnabled(false);
        assertEquals(PreDeductStatus.DEGRADED, stockService.tryPreDeduct(9L, 50L));
        verify(redisTemplate, never()).execute(any(), anyList(), any());

        properties.setStockPreDeductEnabled(true);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenThrow(new RuntimeException("Redis down"));
        assertEquals(PreDeductStatus.DEGRADED, stockService.tryPreDeduct(9L, 50L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rollbackStock_returnsTrueWhenKeyExistedAndFalseWhenCold() {
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:50", "appt:booked:50")), eq("9"), eq("1")))
                .thenReturn(1L);
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:51", "appt:booked:51")), eq("9"), eq("0")))
                .thenReturn(0L);

        assertTrue(stockService.rollbackStock(50L, 9L, true));
        assertFalse(stockService.rollbackStock(51L, 9L, false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void releaseAfterCommit_defersUntilCommitAndInvokesFallbackOnlyForColdSchedule() {
        TransactionSynchronizationManager.initSynchronization();
        AtomicBoolean fallbackRan = new AtomicBoolean(false);

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("appt:stock:60", "appt:booked:60")), eq("9"), eq("1")))
                .thenReturn(0L);

        stockService.releaseAfterCommit(60L, 9L, () -> fallbackRan.set(true));

        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any(), any());
        assertFalse(fallbackRan.get());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(redisTemplate, times(1)).execute(any(RedisScript.class), eq(List.of("appt:stock:60", "appt:booked:60")), eq("9"), eq("1"));
        assertTrue(fallbackRan.get());
    }

    @Test
    @SuppressWarnings("unchecked")
    void reconcileLoadedSchedules_fixesOnlyDriftedLoadedSchedules() {
        Schedule match = activeSchedule(1L, 7L, LocalDate.now().plusDays(1), 20, 5);   // DB remaining = 15
        Schedule drifted = activeSchedule(2L, 7L, LocalDate.now().plusDays(1), 20, 4); // DB remaining = 16
        Schedule cold = activeSchedule(3L, 7L, LocalDate.now().plusDays(1), 20, 0);    // not in Redis

        when(scheduleMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(match, drifted, cold));
        when(valueOps.multiGet(List.of("appt:stock:1", "appt:stock:2", "appt:stock:3")))
                .thenReturn(Arrays.asList("15", "12", null));
        when(valueOps.setIfAbsent(eq("lock:appt:stock:init:2"), anyString(), any(Duration.class))).thenReturn(true);
        when(scheduleMapper.selectById(2L)).thenReturn(drifted);
        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        int fixed = stockService.reconcileLoadedSchedules();

        assertEquals(1, fixed);
        verify(valueOps).set(eq("appt:stock:2"), eq("16"), any(Duration.class));
        verify(valueOps, never()).set(eq("appt:stock:1"), anyString(), any(Duration.class));
        verify(valueOps, never()).set(eq("appt:stock:3"), anyString(), any(Duration.class));
    }

    @Test
    void syncSchedule_evictsKeysWhenScheduleStopped() {
        Schedule stopped = activeSchedule(70L, 7L, LocalDate.now().plusDays(1), 20, 0);
        stopped.setStatus(0);
        when(valueOps.setIfAbsent(eq("lock:appt:stock:init:70"), anyString(), any(Duration.class))).thenReturn(true);
        when(scheduleMapper.selectById(70L)).thenReturn(stopped);

        boolean synced = stockService.syncSchedule(70L);

        assertFalse(synced);
        verify(redisTemplate).delete(List.of("appt:stock:70", "appt:booked:70"));
    }

    private Schedule activeSchedule(Long id, Long doctorId, LocalDate date, int maxPatients, int reservedCount) {
        Schedule s = new Schedule();
        s.setId(id);
        s.setDoctorId(doctorId);
        s.setScheduleDate(date);
        s.setPeriod("AM");
        s.setMaxPatients(maxPatients);
        s.setReservedCount(reservedCount);
        s.setStatus(1);
        return s;
    }
}
