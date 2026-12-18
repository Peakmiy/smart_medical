package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.config.InternalAiAuthInterceptor;
import com.example.smart_medical_system.config.LlmConfig;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiToolQueryServiceImplTest {

    @Mock
    private DepartmentCacheService departmentCacheService;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private PatientMapper patientMapper;
    @Spy
    private AppointmentProperties appointmentProperties = new AppointmentProperties();

    @InjectMocks
    private AiToolQueryServiceImpl service;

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
    @SuppressWarnings("unchecked")
    void queryScheduleAvailability_broadQueryReturnsDepartmentSummary() {
        Department d1 = dept(1L, "消化内科");
        Department d2 = dept(2L, "呼吸内科");
        Doctor doc1 = doctor(10L, 1L, "李明", "主任医师", "胃炎、反流性食管炎");
        Doctor doc2 = doctor(11L, 2L, "林浩", "主任医师", "哮喘、慢阻肺");

        Schedule s1 = schedule(100L, 10L, LocalDate.of(2026, 12, 12), "AM", 20, 5, 1);
        Schedule s2 = schedule(101L, 11L, LocalDate.of(2026, 12, 12), "AM", 20, 18, 1);

        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(d1, d2));
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(doc1, doc2));
        when(scheduleCacheService.getSchedulesByDateRange(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 12)))
                .thenReturn(List.of(s1, s2));

        Map<String, Object> res = service.queryScheduleAvailability("2026-12-12", null, null, null, null);

        assertEquals("SUMMARY", res.get("mode"));
        assertNull(res.get("schedules"));
        List<Map<String, Object>> depts = (List<Map<String, Object>>) res.get("departments");
        assertEquals(2, depts.size());
        assertEquals("消化内科", depts.get(0).get("deptName"));
        assertEquals(15, depts.get(0).get("remainingSlots"));
        assertEquals("充足", depts.get(0).get("statusLabel"));
        assertEquals("呼吸内科", depts.get(1).get("deptName"));
        assertEquals(2, depts.get(1).get("remainingSlots"));
        assertEquals("紧张", depts.get(1).get("statusLabel"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void queryScheduleAvailability_specificDeptTruncatesAt20() {
        Department d1 = dept(1L, "消化内科");
        Doctor doc1 = doctor(10L, 1L, "李明", "主任医师", "胃炎");

        List<Schedule> many = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            many.add(schedule(200L + i, 10L, LocalDate.of(2026, 12, 12).plusDays(i / 2), i % 2 == 0 ? "AM" : "PM", 20, 3, 1));
        }

        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(d1));
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(doc1));
        when(scheduleCacheService.getSchedulesByDateRange(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 25)))
                .thenReturn(many);

        Map<String, Object> res = service.queryScheduleAvailability("2026-12-12", "2026-12-25", "消化内科", null, null);

        assertEquals("DETAIL", res.get("mode"));
        assertEquals(true, res.get("truncated"));
        assertEquals(25, res.get("totalMatched"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) res.get("schedules");
        assertEquals(20, rows.size());
        assertEquals("李明", rows.get(0).get("doctorName"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchDoctors_matchesSpecialtyAndSanitizesSensitiveFields() {
        Department d1 = dept(1L, "消化内科");
        Doctor doc1 = doctor(10L, 1L, "李明", "主任医师", "反流性食管炎、胃溃疡");
        doc1.setUsername("liming");
        doc1.setPassword("$2a$10$secret");

        Schedule upcoming = schedule(301L, 10L, LocalDate.now().plusDays(1), "AM", 20, 8, 1);

        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(d1));
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(doc1));
        when(scheduleCacheService.getSchedulesByDateRange(any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(upcoming));

        Map<String, Object> res = service.searchDoctors("消化内科", "反流性食管炎", 5);

        List<Map<String, Object>> doctors = (List<Map<String, Object>>) res.get("doctors");
        assertEquals(1, doctors.size());
        Map<String, Object> row = doctors.get(0);
        assertEquals("李明", row.get("name"));
        assertEquals(new BigDecimal("50.00"), row.get("consultationFee"));
        assertEquals(12, row.get("upcoming7DaysAvailableSlots"));
        assertNotNull(row.get("nextAvailable"));
        assertFalse(row.containsKey("password"));
        assertFalse(row.containsKey("username"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listPatientAppointments_returnsSanitizedRecordsAndCapsLimit() {
        Department d1 = dept(1L, "消化内科");
        Doctor doc1 = doctor(10L, 1L, "李明", "主任医师", "胃炎");

        List<Appointment> appts = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Appointment a = new Appointment();
            a.setId(500L + i);
            a.setPatientId(42L);
            a.setDoctorId(10L);
            a.setAppointmentDate(LocalDate.of(2026, 12, 12));
            a.setPeriod("AM");
            a.setStatus("PAID");
            a.setFee(new BigDecimal("50.00"));
            a.setPayMethod("WECHAT");
            a.setRefundStatus("NONE");
            a.setCreateTime(LocalDateTime.of(2026, 12, 11, 10, 0));
            appts.add(a);
        }

        Patient patient = new Patient();
        patient.setId(42L);
        patient.setName("张小明");
        patient.setPhone("13800138000");
        patient.setIdCard("110101199001011234");
        patient.setPassword("secret");

        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(appts);
        when(doctorMapper.selectBatchIds(List.of(10L))).thenReturn(List.of(doc1));
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(d1));
        when(patientMapper.selectById(42L)).thenReturn(patient);

        Map<String, Object> res = service.listPatientAppointments(42L, "已支付", null, false, 99);

        assertEquals("张小明", res.get("patientName"));
        assertEquals(20, res.get("totalMatched"));
        assertEquals(true, res.get("truncated"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) res.get("appointments");
        assertEquals(15, rows.size());
        assertEquals("已支付（待就诊）", rows.get(0).get("statusLabel"));
        assertEquals(new BigDecimal("50.00"), rows.get(0).get("fee"));
        assertEquals("微信支付", rows.get(0).get("payMethodLabel"));
        assertEquals("NONE", rows.get(0).get("refundStatus"));
        assertFalse(rows.get(0).containsKey("password"));
        assertFalse(rows.get(0).containsKey("idCard"));
        assertFalse(rows.get(0).containsKey("phone"));
        assertFalse(res.containsKey("password"));
        assertFalse(res.containsKey("idCard"));
        assertFalse(res.containsKey("phone"));
    }

    @Test
    void internalAuthInterceptor_enforcesSharedToken() {
        LlmConfig cfg = new LlmConfig();
        cfg.getAgent().setInternalToken("secret-token-123");
        InternalAiAuthInterceptor interceptor = new InternalAiAuthInterceptor(cfg);

        MockHttpServletRequest missingReq = new MockHttpServletRequest("GET", "/api/internal/ai/schedules/availability");
        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(missingReq, new MockHttpServletResponse(), new Object()));
        assertEquals(ErrorCode.FORBIDDEN.getCode(), ex1.getCode());

        MockHttpServletRequest wrongReq = new MockHttpServletRequest("GET", "/api/internal/ai/schedules/availability");
        wrongReq.addHeader(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, "wrong");
        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(wrongReq, new MockHttpServletResponse(), new Object()));
        assertEquals(ErrorCode.FORBIDDEN.getCode(), ex2.getCode());

        MockHttpServletRequest okReq = new MockHttpServletRequest("GET", "/api/internal/ai/schedules/availability");
        okReq.addHeader(InternalAiAuthInterceptor.HEADER_INTERNAL_TOKEN, "secret-token-123");
        assertTrue(interceptor.preHandle(okReq, new MockHttpServletResponse(), new Object()));
    }

    private Department dept(Long id, String name) {
        Department d = new Department();
        d.setId(id);
        d.setName(name);
        return d;
    }

    private Doctor doctor(Long id, Long deptId, String name, String title, String specialty) {
        Doctor d = new Doctor();
        d.setId(id);
        d.setDeptId(deptId);
        d.setName(name);
        d.setTitle(title);
        d.setSpecialty(specialty);
        d.setStatus(1);
        return d;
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
