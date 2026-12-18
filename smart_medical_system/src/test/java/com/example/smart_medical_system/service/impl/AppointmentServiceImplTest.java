package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.dto.AppointmentConfigVO;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentLockService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DepartmentCacheService;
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

import java.math.BigDecimal;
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
    private DepartmentCacheService departmentCacheService;
    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private AppointmentDelayQueueService delayQueueService;
    @Mock
    private AppointmentLockService appointmentLockService;
    @Mock
    private AppointmentStockService appointmentStockService;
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
                departmentCacheService,
                consultationMapper,
                patientMapper,
                scheduleCacheService,
                delayQueueService,
                appointmentLockService,
                appointmentStockService,
                realtimeNotificationService,
                appointmentProperties,
                transactionManager
        );
        // 默认放行降级分支，预扣分支用例单独显式配置
        lenient().when(appointmentStockService.tryPreDeduct(any(), any()))
                .thenReturn(AppointmentStockService.PreDeductStatus.DEGRADED);
        lenient().doAnswer(inv -> {
            Runnable onCold = inv.getArgument(2);
            if (onCold != null) {
                onCold.run();
            }
            return null;
        }).when(appointmentStockService).releaseAfterCommit(any(), any(), any());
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
        // 验证顺序：加锁 -> 事务提交 -> 解锁 -> 外部副作用（缓存失效/延时队列/实时通知）
        InOrder order = inOrder(
                appointmentLockService,
                transactionManager,
                scheduleCacheService,
                delayQueueService,
                realtimeNotificationService);
        order.verify(appointmentLockService).tryLockCreate(9L, 50L);
        order.verify(transactionManager).commit(txStatus);
        order.verify(appointmentLockService).unlock(handle);
        order.verify(scheduleCacheService).evict(7L, schedule.getScheduleDate());
        order.verify(delayQueueService).enqueue(eq(301L), any(LocalDateTime.class));
        order.verify(realtimeNotificationService).notifyDoctorAppointmentCreated(created);
    }

    @Test
    void create_returnsCommittedAppointmentEvenWhenPostCommitSideEffectFails() {
        AppointmentLockService.LockHandle handle = AppointmentLockService.LockHandle.acquired("lock:appt:create:9:50", "tok-3");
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
            a.setId(302L);
            return 1;
        }).when(appointmentMapper).insert(any(Appointment.class));
        doThrow(new RuntimeException("redis timeout"))
                .when(scheduleCacheService).evict(7L, schedule.getScheduleDate());

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        Appointment created = appointmentService.create(9L, req);

        assertEquals(302L, created.getId());
        verify(transactionManager).commit(txStatus);
        verify(appointmentLockService).unlock(handle);
        verify(delayQueueService).enqueue(eq(302L), any(LocalDateTime.class));
        verify(realtimeNotificationService).notifyDoctorAppointmentCreated(created);
    }

    @Test
    void create_preDeductSuccessSkipsLockAndEvictWhilePersistingSynchronously() {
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

        when(appointmentStockService.tryPreDeduct(9L, 50L))
                .thenReturn(AppointmentStockService.PreDeductStatus.SUCCESS);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        doAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            a.setId(305L);
            return 1;
        }).when(appointmentMapper).insert(any(Appointment.class));

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        Appointment created = appointmentService.create(9L, req);

        assertEquals(305L, created.getId());
        // 预扣成功模式不再获取挂号防重短锁，也不淘汰排班静态大缓存（余号由 MGET appt:stock 实时拼装）
        verify(appointmentLockService, never()).tryLockCreate(any(), any());
        verify(scheduleCacheService, never()).evict(any(), any());
        verify(delayQueueService).enqueue(eq(305L), any(LocalDateTime.class));
        verify(realtimeNotificationService).notifyDoctorAppointmentCreated(created);
    }

    @Test
    void create_preDeductOutOfStockAndAlreadyBookedFailFastWithoutDbAccess() {
        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        when(appointmentStockService.tryPreDeduct(9L, 50L))
                .thenReturn(AppointmentStockService.PreDeductStatus.OUT_OF_STOCK);
        BusinessException outOfStock = assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        assertEquals(ErrorCode.APPOINTMENT_CONFLICT.getCode(), outOfStock.getCode());
        assertTrue(outOfStock.getMessage().contains("号源已满"));

        when(appointmentStockService.tryPreDeduct(9L, 50L))
                .thenReturn(AppointmentStockService.PreDeductStatus.ALREADY_BOOKED);
        BusinessException dup = assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        assertEquals(ErrorCode.APPOINTMENT_CONFLICT.getCode(), dup.getCode());
        assertTrue(dup.getMessage().contains("请勿重复挂号"));

        verify(scheduleMapper, never()).selectById(any());
        verify(transactionManager, never()).getTransaction(any());
    }

    @Test
    void create_preDeductDuplicateKeyRestoresStockOnlyAndKeepsBookedMember() {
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

        when(appointmentStockService.tryPreDeduct(9L, 50L))
                .thenReturn(AppointmentStockService.PreDeductStatus.SUCCESS);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(appointmentMapper.insert(any(Appointment.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry"));

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        verify(appointmentStockService).rollbackStock(50L, 9L, false);
    }

    @Test
    void create_preDeductDbFullTriggersSyncScheduleInsteadOfIncrementingDriftedStock() {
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

        when(appointmentStockService.tryPreDeduct(9L, 50L))
                .thenReturn(AppointmentStockService.PreDeductStatus.SUCCESS);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(50L)).thenReturn(schedule);
        when(doctorMapper.selectById(7L)).thenReturn(doctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(50L);

        assertThrows(BusinessException.class, () -> appointmentService.create(9L, req));
        verify(appointmentStockService).syncSchedule(50L);
        verify(appointmentStockService, never()).rollbackStock(any(), any(), anyBoolean());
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
        verify(scheduleCacheService, never()).evict(any(), any());
        verify(delayQueueService, never()).enqueue(any(), any());
        verify(realtimeNotificationService, never()).notifyDoctorAppointmentCreated(any());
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

    @Test
    void listByDoctor_fillsPatientInfoWithFallbackAndSupportsDateFilter() {
        LocalDate targetDate = LocalDate.of(2026, 12, 14);

        Appointment a1 = new Appointment();
        a1.setId(40L);
        a1.setDoctorId(7L);
        a1.setPatientId(1L);
        a1.setAppointmentDate(targetDate);
        a1.setPeriod("AM");

        Appointment a2 = new Appointment();
        a2.setId(41L);
        a2.setDoctorId(7L);
        a2.setPatientId(2L);
        a2.setAppointmentDate(targetDate);
        a2.setPeriod("PM");

        Appointment a3 = new Appointment();
        a3.setId(42L);
        a3.setDoctorId(7L);
        a3.setPatientId(3L);
        a3.setAppointmentDate(targetDate);
        a3.setPeriod("PM");

        Page<Appointment> pageResult = new Page<>(1, 20, 3);
        pageResult.setRecords(List.of(a1, a2, a3));

        Patient p1 = new Patient();
        p1.setId(1L);
        p1.setName("张小明");
        p1.setGender(1);
        p1.setAge(28);
        p1.setPhone("13800001001");

        Patient p2 = new Patient();
        p2.setId(2L);
        p2.setName("  ");
        p2.setGender(2);
        p2.setAge(null);
        p2.setPhone("13912345678");

        when(appointmentMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(pageResult);
        when(patientMapper.selectBatchIds(any())).thenReturn(List.of(p1, p2));

        Page<Appointment> res = appointmentService.listByDoctor(7L, "PAID", targetDate, 1, 20);

        assertEquals(3, res.getRecords().size());
        assertEquals("张小明", res.getRecords().get(0).getPatientName());
        assertEquals(1, res.getRecords().get(0).getPatientGender());
        assertEquals(28, res.getRecords().get(0).getPatientAge());

        assertEquals("用户139****5678", res.getRecords().get(1).getPatientName());
        assertEquals(2, res.getRecords().get(1).getPatientGender());
        assertNull(res.getRecords().get(1).getPatientAge());

        assertEquals("患者 #3", res.getRecords().get(2).getPatientName());
        assertNull(res.getRecords().get(2).getPatientGender());
        assertNull(res.getRecords().get(2).getPatientAge());
    }

    @Test
    void getConfig_returnsEffectiveUnpaidTimeoutMinutes() {
        appointmentProperties.setUnpaidTimeoutMinutes(1);
        AppointmentConfigVO config = appointmentService.getConfig();
        assertEquals(1L, config.getUnpaidTimeoutMinutes());
        assertEquals(new BigDecimal("15.00"), config.getTitleDefaultFees().get("主治医师"));
        assertEquals(new BigDecimal("30.00"), config.getTitleDefaultFees().get("副主任医师"));
        assertEquals(new BigDecimal("50.00"), config.getTitleDefaultFees().get("主任医师"));
        assertEquals(new BigDecimal("15.00"), config.getFallbackFee());

        appointmentProperties.setUnpaidTimeoutMinutes(0);
        assertEquals(1L, appointmentService.getConfig().getUnpaidTimeoutMinutes());
    }

    @Test
    void create_snapshotsDoctorConsultationFeeAndSupportsFreeClinicDirectPaid() {
        AppointmentLockService.LockHandle handle = AppointmentLockService.LockHandle.acquired("lock:appt:create:9:51", "tok-free");
        TransactionStatus txStatus = mock(TransactionStatus.class);
        Schedule schedule = new Schedule();
        schedule.setId(51L);
        schedule.setDoctorId(8L);
        schedule.setScheduleDate(LocalDate.now().plusDays(1));
        schedule.setPeriod("PM");
        schedule.setStatus(1);

        Doctor freeDoctor = new Doctor();
        freeDoctor.setId(8L);
        freeDoctor.setTitle("主任医师");
        freeDoctor.setConsultationFee(BigDecimal.ZERO);
        freeDoctor.setStatus(1);

        when(appointmentLockService.tryLockCreate(9L, 51L)).thenReturn(handle);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(scheduleMapper.selectById(51L)).thenReturn(schedule);
        when(doctorMapper.selectById(8L)).thenReturn(freeDoctor);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        doAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            a.setId(310L);
            return 1;
        }).when(appointmentMapper).insert(any(Appointment.class));

        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setScheduleId(51L);

        Appointment created = appointmentService.create(9L, req);

        assertEquals(310L, created.getId());
        assertEquals(new BigDecimal("0.00"), created.getFee());
        assertEquals("PAID", created.getStatus());
        assertEquals("FREE", created.getPayMethod());
        assertEquals("NONE", created.getRefundStatus());
        assertNotNull(created.getPayTime());
        assertNotNull(created.getPayTradeNo());
        assertTrue(created.getPayTradeNo().startsWith("SM"));
        verify(delayQueueService, never()).enqueue(any(), any());
        verify(realtimeNotificationService).notifyDoctorAppointmentCreated(created);
        verify(realtimeNotificationService).notifyDoctorAppointmentPaid(created);
    }

    @Test
    void pay_recordsPayMethodTradeNoAndRejectsInvalidPayMethod() {
        Appointment active = new Appointment();
        active.setId(105L);
        active.setPatientId(9L);
        active.setStatus("UNPAID");
        active.setFee(new BigDecimal("30.00"));
        active.setCreateTime(LocalDateTime.now().minusMinutes(2));

        when(appointmentMapper.selectById(105L)).thenReturn(active);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        Appointment paid = appointmentService.pay(105L, 9L, "ALIPAY");

        assertEquals("PAID", paid.getStatus());
        assertEquals("ALIPAY", paid.getPayMethod());
        assertNotNull(paid.getPayTradeNo());
        assertTrue(paid.getPayTradeNo().startsWith("SM"));
        assertNotNull(paid.getPayTime());
        verify(delayQueueService).remove(105L);
        verify(realtimeNotificationService).notifyDoctorAppointmentPaid(active);

        BusinessException invalidEx = assertThrows(BusinessException.class,
                () -> appointmentService.pay(105L, 9L, "CRYPTO"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), invalidEx.getCode());

        BusinessException freeEx = assertThrows(BusinessException.class,
                () -> appointmentService.pay(105L, 9L, "FREE"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), freeEx.getCode());
    }

    @Test
    void pay_rejectsSuspendedSchedule() {
        Appointment active = new Appointment();
        active.setId(108L);
        active.setPatientId(9L);
        active.setScheduleId(88L);
        active.setStatus("UNPAID");
        active.setCreateTime(LocalDateTime.now().minusMinutes(2));

        Schedule suspended = new Schedule();
        suspended.setId(88L);
        suspended.setStatus(0);

        when(appointmentMapper.selectById(108L)).thenReturn(active);
        when(scheduleMapper.selectById(88L)).thenReturn(suspended);

        BusinessException ex = assertThrows(BusinessException.class, () -> appointmentService.pay(108L, 9L));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("已停诊"));
        verify(appointmentMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void cancel_paidAppointmentMarksRefundedAndReleasesSlot() {
        LocalDate date = LocalDate.now().plusDays(1);
        Appointment paid = new Appointment();
        paid.setId(106L);
        paid.setPatientId(9L);
        paid.setDoctorId(7L);
        paid.setScheduleId(50L);
        paid.setAppointmentDate(date);
        paid.setStatus("PAID");
        paid.setFee(new BigDecimal("50.00"));

        when(appointmentMapper.selectById(106L)).thenReturn(paid);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertDoesNotThrow(() -> appointmentService.cancel(106L, 9L));
        verify(appointmentMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(scheduleMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(scheduleCacheService).evict(7L, date);
        verify(delayQueueService).remove(106L);
        verify(realtimeNotificationService).notifyDoctorAppointmentCancelled(paid);
    }

    @Test
    void listByPatientWithDetail_filtersByDoctorDeptAndDateRange() {
        Doctor doc = new Doctor();
        doc.setId(7L);
        doc.setName("高峰");
        doc.setTitle("主任医师");
        doc.setDeptId(3L);
        doc.setAvatar("/uploads/doc7.png");

        Department dept = new Department();
        dept.setId(3L);
        dept.setName("呼吸内科");

        Appointment appt = new Appointment();
        appt.setId(46L);
        appt.setPatientId(9L);
        appt.setDoctorId(7L);
        appt.setAppointmentDate(LocalDate.of(2026, 12, 19));
        appt.setPeriod("AM");
        appt.setStatus("PAID");
        appt.setFee(BigDecimal.ZERO);

        Page<Appointment> apptPage = new Page<>(1, 8, 1);
        apptPage.setRecords(List.of(appt));

        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(doc));
        when(appointmentMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(apptPage);
        when(doctorMapper.selectBatchIds(List.of(7L))).thenReturn(List.of(doc));
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(dept));

        Page<AppointmentVO> res = appointmentService.listByPatientWithDetail(
                9L, "PAID", "高峰 医生", 3L,
                LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 20), 1, 8);

        assertEquals(1, res.getTotal());
        assertEquals(1, res.getRecords().size());
        AppointmentVO vo = res.getRecords().get(0);
        assertEquals(46L, vo.getId());
        assertEquals("高峰", vo.getDoctorName());
        assertEquals("主任医师", vo.getDoctorTitle());
        assertEquals("呼吸内科", vo.getDepartmentName());
        verify(doctorMapper).selectList(any(LambdaQueryWrapper.class));
        verify(appointmentMapper).selectPage(any(Page.class), any(LambdaQueryWrapper.class));
    }

    @Test
    void listByPatientWithDetail_returnsEmptyPageImmediatelyWhenNoDoctorMatchesFilter() {
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        Page<AppointmentVO> res = appointmentService.listByPatientWithDetail(
                9L, null, "不存在医生", 3L, null, null, 1, 8);

        assertEquals(0, res.getTotal());
        assertTrue(res.getRecords().isEmpty());
        verify(appointmentMapper, never()).selectPage(any(Page.class), any(LambdaQueryWrapper.class));
    }

    @Test
    void listByPatient_rejectsInvalidDateRange() {
        BusinessException ex = assertThrows(BusinessException.class, () ->
                appointmentService.listByPatient(
                        9L, null, null, null,
                        LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 18), 1, 8));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("开始日期不能晚于结束日期"));
        verify(appointmentMapper, never()).selectPage(any(Page.class), any(LambdaQueryWrapper.class));
    }
}
