package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.dto.AdminDoctorRequest;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.AdminScheduleVO;
import com.example.smart_medical_system.dto.BatchDeleteScheduleResponse;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import com.example.smart_medical_system.service.ScheduleManagementService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminServiceScheduleTest {

    @Mock
    private AdminMapper adminMapper;
    @Mock
    private DepartmentMapper departmentMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private MedicineMapper medicineMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private DepartmentCacheService departmentCacheService;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private AppointmentStockService appointmentStockService;
    @Mock
    private ScheduleManagementService scheduleManagementService;
    @Spy
    private AppointmentProperties appointmentProperties = new AppointmentProperties();

    @InjectMocks
    private AdminServiceImpl adminService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Doctor.class);
        TableInfoHelper.initTableInfo(assistant, Department.class);
        TableInfoHelper.initTableInfo(assistant, Schedule.class);
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
    }

    @Test
    void listSchedules_returnsEmptyWhenDoctorNameMatchesNoDoctor() {
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        Page<AdminScheduleVO> result = adminService.listSchedules(null, "不存在的医生", null, 1, 10);

        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getRecords().isEmpty());
        verify(scheduleMapper, never()).selectPage(any(), any());
    }

    @Test
    void listSchedules_enrichesDoctorNameAndDeptName() {
        Doctor doc = new Doctor();
        doc.setId(7L);
        doc.setDeptId(3L);
        doc.setName("张伟");

        Department dept = new Department();
        dept.setId(3L);
        dept.setName("心血管内科");

        Schedule schedule = new Schedule();
        schedule.setId(101L);
        schedule.setDoctorId(7L);
        schedule.setScheduleDate(LocalDate.of(2026, 12, 11));
        schedule.setPeriod("AM");
        schedule.setMaxPatients(20);
        schedule.setReservedCount(1);
        schedule.setStatus(1);

        Page<Schedule> schedulePage = new Page<>(1, 10, 1);
        schedulePage.setRecords(List.of(schedule));

        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(doc));
        when(scheduleMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(schedulePage);
        when(doctorMapper.selectBatchIds(List.of(7L))).thenReturn(List.of(doc));
        when(departmentMapper.selectBatchIds(List.of(3L))).thenReturn(List.of(dept));

        Page<AdminScheduleVO> result = adminService.listSchedules(null, "张", LocalDate.of(2026, 12, 11), 1, 10);

        assertEquals(1, result.getTotal());
        assertEquals(1, result.getRecords().size());
        AdminScheduleVO vo = result.getRecords().get(0);
        assertEquals(101L, vo.getId());
        assertEquals(7L, vo.getDoctorId());
        assertEquals("张伟", vo.getDoctorName());
        assertEquals("心血管内科", vo.getDeptName());
        assertEquals("AM", vo.getPeriod());
    }

    @Test
    void deleteSchedule_delegatesToScheduleManagementService() {
        adminService.deleteSchedule(12L);
        verify(scheduleManagementService).deleteSchedule(12L, null);
    }

    @Test
    void getScheduleImpact_delegatesToScheduleManagementService() {
        ScheduleImpactVO impact = new ScheduleImpactVO(12L, 1, 2, 2, 0, 0, true, null);
        when(scheduleManagementService.getSuspendImpact(12L, null)).thenReturn(impact);

        ScheduleImpactVO res = adminService.getScheduleImpact(12L);
        assertSame(impact, res);
    }

    @Test
    void batchDeleteSchedules_deletesValidAndSkipsReserved() {
        Schedule deletable = new Schedule();
        deletable.setId(1L);
        deletable.setReservedCount(0);

        Schedule reserved = new Schedule();
        reserved.setId(2L);
        reserved.setReservedCount(2);

        Schedule hasCompletedAppt = new Schedule();
        hasCompletedAppt.setId(3L);
        hasCompletedAppt.setReservedCount(0);

        when(scheduleMapper.selectById(1L)).thenReturn(deletable);
        when(scheduleMapper.selectById(2L)).thenReturn(reserved);
        when(scheduleMapper.selectById(3L)).thenReturn(hasCompletedAppt);
        when(appointmentMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L, 1L);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);
        when(scheduleMapper.delete(any(LambdaQueryWrapper.class))).thenReturn(1);

        BatchDeleteScheduleResponse resp = adminService.batchDeleteSchedules(List.of(1L, 2L, 3L, 2L));

        assertEquals(1, resp.getDeletedCount());
        assertEquals(2, resp.getSkippedCount());
        assertEquals(List.of(2L, 3L), resp.getSkippedIds());
        verify(appointmentStockService).evictBatchAfterCommit(List.of(1L));
    }

    @Test
    void addSchedule_validatesAndInsertsScheduleWithCacheSync() {
        Doctor doc = new Doctor();
        doc.setId(7L);
        when(doctorMapper.selectById(7L)).thenReturn(doc);
        when(scheduleMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        doAnswer(inv -> {
            Schedule s = inv.getArgument(0);
            s.setId(88L);
            return 1;
        }).when(scheduleMapper).insert(any(Schedule.class));

        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setDoctorId(7L);
        req.setScheduleDate(LocalDate.now().plusDays(1));
        req.setPeriod("AM");
        req.setMaxPatients(25);

        Schedule created = adminService.addSchedule(req);

        assertEquals(88L, created.getId());
        assertEquals(0, created.getReservedCount());
        assertEquals(25, created.getMaxPatients());
        assertEquals(1, created.getStatus());
        verify(scheduleCacheService).evict(7L, req.getScheduleDate());
        verify(appointmentStockService).syncAfterCommit(88L);
    }

    @Test
    void updateSchedule_delegatesToScheduleManagementServiceWithAdminNotification() {
        AdminScheduleRequest req = new AdminScheduleRequest();
        req.setMaxPatients(25);
        ScheduleUpdateResultVO expected = new ScheduleUpdateResultVO(50L, 1, 0, 0, 0);
        when(scheduleManagementService.updateSchedule(50L, req, null, true)).thenReturn(expected);

        ScheduleUpdateResultVO actual = adminService.updateSchedule(50L, req);

        assertSame(expected, actual);
        verify(scheduleManagementService).updateSchedule(50L, req, null, true);
    }

    @Test
    void addDoctor_appliesDefaultFeeByTitleAndAllowsCustomOverride() {
        when(passwordEncoder.encode("doctor123")).thenReturn("hashed");
        when(doctorMapper.insert(any(Doctor.class))).thenReturn(1);

        AdminDoctorRequest defaultReq = new AdminDoctorRequest();
        defaultReq.setDeptId(1L);
        defaultReq.setUsername("chief_doc");
        defaultReq.setPassword("doctor123");
        defaultReq.setName("张主任");
        defaultReq.setTitle("主任医师");

        Doctor chief = adminService.addDoctor(defaultReq);
        assertEquals(new BigDecimal("50.00"), chief.getConsultationFee());

        AdminDoctorRequest customReq = new AdminDoctorRequest();
        customReq.setDeptId(1L);
        customReq.setUsername("free_doc");
        customReq.setPassword("doctor123");
        customReq.setName("义诊医生");
        customReq.setTitle("副主任医师");
        customReq.setConsultationFee(BigDecimal.ZERO);

        Doctor free = adminService.addDoctor(customReq);
        assertEquals(new BigDecimal("0.00"), free.getConsultationFee());
    }
}
