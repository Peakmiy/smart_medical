package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleManagementServiceImplTest {

    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private AppointmentStockService appointmentStockService;
    @Mock
    private AppointmentDelayQueueService delayQueueService;
    @Mock
    private RealtimeNotificationService realtimeNotificationService;

    @InjectMocks
    private ScheduleManagementServiceImpl service;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Doctor.class);
        TableInfoHelper.initTableInfo(assistant, Schedule.class);
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
    }

    @Test
    void getSuspendImpact_aggregatesCountsAndBlocksWhenInProgressExists() {
        Schedule schedule = activeFutureSchedule(10L, 7L, 4);
        when(scheduleMapper.selectById(10L)).thenReturn(schedule);

        Appointment unpaid = appt(1L, 101L, 7L, 10L, "UNPAID", new BigDecimal("30.00"));
        Appointment paidWithFee = appt(2L, 102L, 7L, 10L, "PAID", new BigDecimal("30.00"));
        Appointment paidFree = appt(3L, 103L, 7L, 10L, "PAID", BigDecimal.ZERO);
        Appointment inProgress = appt(4L, 104L, 7L, 10L, "IN_PROGRESS", new BigDecimal("30.00"));
        Appointment completed = appt(5L, 105L, 7L, 10L, "COMPLETED", new BigDecimal("30.00"));

        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(unpaid, paidWithFee, paidFree, inProgress, completed));

        ScheduleImpactVO impact = service.getSuspendImpact(10L, 7L);

        assertEquals(1, impact.getUnpaidCount());
        assertEquals(2, impact.getPaidCount());
        assertEquals(1, impact.getRefundableCount());
        assertEquals(1, impact.getInProgressCount());
        assertEquals(1, impact.getCompletedCount());
        assertFalse(impact.isCanSuspend());
        assertNotNull(impact.getBlockReason());
        assertTrue(impact.getBlockReason().contains("正在就诊中"));
    }

    @Test
    void getSuspendImpact_rejectsDoctorAccessingOtherDoctorSchedule() {
        Schedule schedule = activeFutureSchedule(10L, 7L, 0);
        when(scheduleMapper.selectById(10L)).thenReturn(schedule);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getSuspendImpact(10L, 99L));
        assertEquals(ErrorCode.FORBIDDEN.getCode(), ex.getCode());
    }

    @Test
    void updateSchedule_rejectsChangingKeyFieldsWhenActiveAppointmentsExist() {
        Schedule before = activeFutureSchedule(50L, 7L, 2);
        when(scheduleMapper.selectById(50L)).thenReturn(before);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setScheduleDate(LocalDate.now().plusDays(3));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateSchedule(50L, req, null, true));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("禁止修改医生、日期或时段"));
        verify(scheduleMapper, never()).updateById(any(Schedule.class));
    }

    @Test
    void updateSchedule_allowsAdjustingMaxPatientsWhenActiveAppointmentsExistAndNotifiesDoctor() {
        Schedule before = activeFutureSchedule(50L, 7L, 5);
        when(scheduleMapper.selectById(50L)).thenReturn(before);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setMaxPatients(30);

        ScheduleUpdateResultVO res = service.updateSchedule(50L, req, null, true);

        assertEquals(50L, res.getScheduleId());
        assertEquals(1, res.getStatus());
        assertEquals(0, res.getCancelledCount());
        verify(scheduleMapper).updateById(any(Schedule.class));
        verify(scheduleCacheService).evictBatch(anyList());
        verify(appointmentStockService).syncAfterCommit(50L);
        verify(realtimeNotificationService).notifyDoctorScheduleUpdated(any(Schedule.class), contains("30"));
    }

    @Test
    void updateSchedule_rejectsMaxPatientsLessThanReservedCount() {
        Schedule before = activeFutureSchedule(50L, 7L, 8);
        when(scheduleMapper.selectById(50L)).thenReturn(before);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setMaxPatients(5);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateSchedule(50L, req, null, true));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(scheduleMapper, never()).updateById(any(Schedule.class));
    }

    @Test
    void updateSchedule_rejectsEditingPastSchedule() {
        Schedule past = activeFutureSchedule(51L, 7L, 0);
        past.setScheduleDate(LocalDate.now().minusDays(1));
        when(scheduleMapper.selectById(51L)).thenReturn(past);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setMaxPatients(30);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateSchedule(51L, req, null, true));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("历史排班"));
    }

    @Test
    void updateSchedule_suspendCancelsUnpaidAndRefundsPaidKeepsCompletedUpdatesStockAndNotifiesAll() {
        Schedule before = activeFutureSchedule(60L, 7L, 4);
        when(scheduleMapper.selectById(60L)).thenReturn(before);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);

        Appointment unpaid = appt(1L, 201L, 7L, 60L, "UNPAID", new BigDecimal("50.00"));
        Appointment paidFee = appt(2L, 202L, 7L, 60L, "PAID", new BigDecimal("50.00"));
        Appointment paidFree = appt(3L, 203L, 7L, 60L, "PAID", BigDecimal.ZERO);
        Appointment completed = appt(4L, 204L, 7L, 60L, "COMPLETED", new BigDecimal("50.00"));

        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(unpaid, paidFee, paidFree, completed));
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(scheduleMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setStatus(0);
        req.setSuspendReason("医生外出学术会议");

        ScheduleUpdateResultVO result = service.updateSchedule(60L, req, null, true);

        assertEquals(60L, result.getScheduleId());
        assertEquals(0, result.getStatus());
        assertEquals(3, result.getCancelledCount());
        assertEquals(1, result.getRefundedCount());
        assertEquals(1, result.getKeptCompletedCount());

        verify(delayQueueService).remove(1L);
        verify(delayQueueService).remove(2L);
        verify(delayQueueService).remove(3L);
        verify(delayQueueService, never()).remove(4L);

        verify(scheduleMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(scheduleCacheService).evictBatch(anyList());
        verify(appointmentStockService).syncAfterCommit(60L);

        verify(realtimeNotificationService).notifyPatientScheduleSuspended(unpaid, "医生外出学术会议", false);
        verify(realtimeNotificationService).notifyPatientScheduleSuspended(paidFee, "医生外出学术会议", true);
        verify(realtimeNotificationService).notifyPatientScheduleSuspended(paidFree, "医生外出学术会议", false);
        verify(realtimeNotificationService).notifyDoctorScheduleSuspended(any(Schedule.class), eq(3), eq(1), eq("医生外出学术会议"));
    }

    @Test
    void updateSchedule_suspendBlocksWhenInProgressAppointmentExists() {
        Schedule before = activeFutureSchedule(61L, 7L, 1);
        when(scheduleMapper.selectById(61L)).thenReturn(before);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(1L);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setStatus(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateSchedule(61L, req, 7L, false));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("正在就诊中"));
        verify(scheduleMapper, never()).updateById(any(Schedule.class));
        verify(realtimeNotificationService, never()).notifyPatientScheduleSuspended(any(), any(), anyBoolean());
    }

    @Test
    void updateSchedule_allowsEditingKeyFieldsWhenNoActiveAppointments() {
        Schedule before = activeFutureSchedule(62L, 7L, 0);
        when(scheduleMapper.selectById(62L)).thenReturn(before);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(scheduleMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setScheduleDate(LocalDate.now().plusDays(4));
        req.setPeriod("PM");
        req.setMaxPatients(25);

        ScheduleUpdateResultVO result = service.updateSchedule(62L, req, 7L, false);

        assertEquals(1, result.getStatus());
        verify(scheduleMapper).updateById(any(Schedule.class));
        verify(appointmentStockService).syncAfterCommit(62L);
        // 医生自行操作时不重复推送管理员通知
        verify(realtimeNotificationService, never()).notifyDoctorScheduleUpdated(any(), any());
    }

    @Test
    void deleteSchedule_enforcesOwnershipAndDetachesCancelled() {
        Schedule schedule = activeFutureSchedule(70L, 7L, 0);
        when(scheduleMapper.selectById(70L)).thenReturn(schedule);

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.deleteSchedule(70L, 88L));
        assertEquals(ErrorCode.FORBIDDEN.getCode(), forbidden.getCode());

        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(scheduleMapper.delete(any(LambdaQueryWrapper.class))).thenReturn(1);

        assertDoesNotThrow(() -> service.deleteSchedule(70L, 7L));
        verify(appointmentStockService).evictAfterCommit(70L);
        verify(scheduleCacheService).evict(7L, schedule.getScheduleDate());
    }

    @Test
    void updateSchedule_resumeRestoresStatusAndSyncsStock() {
        Schedule suspended = activeFutureSchedule(71L, 7L, 0);
        suspended.setStatus(0);
        when(scheduleMapper.selectById(71L)).thenReturn(suspended);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setStatus(1);

        ScheduleUpdateResultVO result = service.updateSchedule(71L, req, null, true);

        assertEquals(1, result.getStatus());
        verify(scheduleMapper).updateById(any(Schedule.class));
        verify(appointmentStockService).syncAfterCommit(71L);
        verify(realtimeNotificationService).notifyDoctorScheduleUpdated(any(Schedule.class), contains("恢复出诊"));
    }

    private Schedule activeFutureSchedule(Long id, Long doctorId, int reserved) {
        Schedule s = new Schedule();
        s.setId(id);
        s.setDoctorId(doctorId);
        s.setScheduleDate(LocalDate.now().plusDays(2));
        s.setPeriod("AM");
        s.setMaxPatients(20);
        s.setReservedCount(reserved);
        s.setStatus(1);
        return s;
    }

    private Appointment appt(Long id, Long patientId, Long doctorId, Long scheduleId, String status, BigDecimal fee) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setPatientId(patientId);
        a.setDoctorId(doctorId);
        a.setScheduleId(scheduleId);
        a.setAppointmentDate(LocalDate.now().plusDays(2));
        a.setPeriod("AM");
        a.setStatus(status);
        a.setFee(fee);
        return a;
    }
}
