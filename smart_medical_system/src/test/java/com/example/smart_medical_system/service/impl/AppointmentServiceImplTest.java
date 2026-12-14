package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentLockService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceImplTest {

    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private AppointmentDelayQueueService delayQueueService;
    @Mock
    private AppointmentLockService appointmentLockService;
    @Mock
    private RealtimeNotificationService realtimeNotificationService;
    @Mock
    private PlatformTransactionManager transactionManager;

    private AppointmentProperties appointmentProperties;
    private AppointmentServiceImpl appointmentService;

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
        appointmentProperties = new AppointmentProperties();
        appointmentProperties.setUnpaidTimeoutMinutes(15);
        appointmentService = new AppointmentServiceImpl(
                appointmentMapper,
                scheduleMapper,
                doctorMapper,
                departmentMapper,
                consultationMapper,
                scheduleCacheService,
                delayQueueService,
                appointmentLockService,
                realtimeNotificationService,
                appointmentProperties,
                transactionManager
        );
    }

    @Test
    void create_enqueuesAppointmentIntoDelayQueueAndUnlocksAfterCommit() {
        AppointmentLockService.LockHandle handle = AppointmentLockService.LockHandle.acquired("lock:appt:create:9:50", "tok-1");
        TransactionStatus txStatus = mock(TransactionStatus.class);
        Schedule schedule = new Schedule();
        schedule.setId(50L);
        schedule.setDoctorId(7L);
        schedule.setScheduleDate(LocalDate.now().plusDays(1));
        schedule.setPeriod("AM");
        schedule.setStatus(1);

        Doctor doctor = new Doctor();
        doctor.setId(7L);
        doctor.setStatus(1);

        when(appointmentLockService.tryLockCreate(9L, 50L)).thenReturn(handle);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        doAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            a.setId(301L);
            return 1;
        }).when(appointmentMapper).insert(any(Appointment.class));

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        Appointment created = appointmentService.create(9L, req);

        assertEquals(301L, created.getId());
        assertEquals("UNPAID", created.getStatus());
        verify(scheduleCacheService).evict(7L, schedule.getScheduleDate());
        verify(delayQueueService).enqueue(eq(301L), any(LocalDateTime.class));

        // 验证锁在事务提交之后才释放
        InOrder order = inOrder(appointmentLockService, transactionManager);
        order.verify(appointmentLockService).tryLockCreate(9L, 50L);
        order.verify(transactionManager).commit(txStatus);
        order.verify(appointmentLockService).unlock(handle);
    }

    @Test
    void create_rejectsConcurrentRequestWhenLockBusy() {
        when(appointmentLockService.tryLockCreate(9L, 50L))
                .thenReturn(AppointmentLockService.LockHandle.busy());

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        BusinessException ex = assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        assertEquals(ErrorCode.APPOINTMENT_CONFLICT.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("请勿重复提交"));
        verify(scheduleMapper, never()).selectById(any());
        verify(appointmentLockService, never()).unlock(any());
    }

    @Test
    void create_translatesDbUniqueConstraintViolationToConflictAndUnlocks() {
        AppointmentLockService.LockHandle handle = AppointmentLockService.LockHandle.acquired("lock:appt:create:9:50", "tok-2");
        TransactionStatus txStatus = mock(TransactionStatus.class);
        Schedule schedule = new Schedule();
        schedule.setId(50L);
        schedule.setDoctorId(7L);
        schedule.setScheduleDate(LocalDate.now().plusDays(1));
        schedule.setPeriod("AM");
        schedule.setStatus(1);

        Doctor doctor = new Doctor();
        doctor.setId(7L);
        doctor.setStatus(1);

        when(appointmentLockService.tryLockCreate(9L, 50L)).thenReturn(handle);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(appointmentMapper.insert(any(Appointment.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry for key uk_patient_schedule_active"));

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        BusinessException ex = assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        assertEquals(ErrorCode.APPOINTMENT_CONFLICT.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("请勿重复挂号"));
        verify(transactionManager).rollback(txStatus);
        verify(appointmentLockService).unlock(handle);
    }

    @Test
    void pay_rejectsExpiredAppointmentAndReleasesSlot() {
        LocalDate date = LocalDate.now().plusDays(1);
        Appointment expired = new Appointment();
        expired.setId(100L);
        expired.setPatientId(9L);
        expired.setDoctorId(7L);
        expired.setScheduleId(50L);
        expired.setAppointmentDate(date);
        expired.setStatus("UNPAID");
        expired.setCreateTime(LocalDateTime.now().minusMinutes(20));

        when(appointmentMapper.selectById(100L)).thenReturn(expired);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> appointmentService.pay(100L, 9L));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("超过支付时限"));

        verify(scheduleMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(scheduleCacheService).evict(7L, date);
        verify(delayQueueService).remove(100L);
    }

    @Test
    void pay_withinTimeoutSucceedsAndRemovesFromDelayQueue() {
        Appointment active = new Appointment();
        active.setId(101L);
        active.setPatientId(9L);
        active.setStatus("UNPAID");
        active.setCreateTime(LocalDateTime.now().minusMinutes(5));

        when(appointmentMapper.selectById(101L)).thenReturn(active);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertDoesNotThrow(() -> appointmentService.pay(101L, 9L));
        verify(delayQueueService).remove(101L);
        verify(realtimeNotificationService).notifyDoctorAppointmentPaid(active);
        verify(scheduleMapper, never()).update(any(), any());
    }

    @Test
    void cancelIfExpired_skipsSlotReleaseWhenAlreadyPaidConcurrently() {
        Appointment expired = new Appointment();
        expired.setId(102L);
        expired.setDoctorId(7L);
        expired.setScheduleId(50L);
        expired.setAppointmentDate(LocalDate.now().plusDays(1));
        expired.setStatus("UNPAID");
        expired.setCreateTime(LocalDateTime.now().minusMinutes(30));

        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(appointmentMapper.selectById(102L)).thenReturn(expired);
        // 模拟并发支付抢先成功，条件更新 status='UNPAID' 影响行数为 0
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        boolean cancelled = appointmentService.cancelIfExpired(102L);

        assertFalse(cancelled);
        verify(scheduleMapper, never()).update(any(), any());
        verify(scheduleCacheService, never()).evict(any(), any());
        verify(delayQueueService).remove(102L);
    }

    @Test
    void cancelIfExpired_reEnqueuesWhenNotYetExpired() {
        Appointment notExpired = new Appointment();
        notExpired.setId(103L);
        notExpired.setStatus("UNPAID");
        notExpired.setCreateTime(LocalDateTime.now().minusMinutes(3));

        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(appointmentMapper.selectById(103L)).thenReturn(notExpired);

        boolean cancelled = appointmentService.cancelIfExpired(103L);

        assertFalse(cancelled);
        verify(appointmentMapper, never()).update(any(), any());
        verify(delayQueueService).enqueue(eq(103L), any(LocalDateTime.class));
    }

    @Test
    void cancelExpiredInDatabase_sweepsAndCancelsExpiredBatch() {
        LocalDate date = LocalDate.now().plusDays(1);
        Appointment expired = new Appointment();
        expired.setId(104L);
        expired.setDoctorId(7L);
        expired.setScheduleId(50L);
        expired.setAppointmentDate(date);
        expired.setStatus("UNPAID");
        expired.setCreateTime(LocalDateTime.now().minusMinutes(25));

        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(expired));
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(appointmentMapper.selectById(104L)).thenReturn(expired);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        int count = appointmentService.cancelExpiredInDatabase();

        assertEquals(1, count);
        verify(scheduleCacheService).evict(7L, date);
        verify(delayQueueService).remove(104L);
    }
}
