package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.ChatMessage;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ChatMessageMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.mapper.PrescriptionOrderMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.websocket.ConsultationWebSocketHandler;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsultationServiceImplTest {

    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private ChatMessageMapper chatMessageMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private DepartmentCacheService departmentCacheService;
    @Mock
    private MedicalRecordMapper medicalRecordMapper;
    @Mock
    private PrescriptionMapper prescriptionMapper;
    @Mock
    private PrescriptionOrderMapper prescriptionOrderMapper;
    @Mock
    private ConsultationWebSocketHandler wsHandler;
    @Mock
    private RealtimeNotificationService realtimeNotificationService;
    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private ConsultationServiceImpl consultationService;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, Consultation.class);
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
        TableInfoHelper.initTableInfo(assistant, Doctor.class);
        TableInfoHelper.initTableInfo(assistant, MedicalRecord.class);
        TableInfoHelper.initTableInfo(assistant, Prescription.class);
        TableInfoHelper.initTableInfo(assistant, PrescriptionOrder.class);
    }

    @Test
    void finishConsultation_updatesStatusAndBroadcastsFinishedEvent() {
        Consultation c = new Consultation();
        c.setId(88L);
        c.setAppointmentId(101L);
        c.setDoctorId(7L);
        c.setPatientId(3L);
        c.setStatus("IN_PROGRESS");

        MedicalRecord mr = new MedicalRecord();
        mr.setId(501L);
        mr.setAppointmentId(101L);
        mr.setChiefComplaint("发热咳嗽 2 天");
        mr.setDiagnosis("急性上呼吸道感染");

        when(consultationMapper.selectById(88L)).thenReturn(c);
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(mr));
        when(consultationMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        consultationService.finishConsultation(88L, 7L);

        verify(consultationMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(appointmentMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(wsHandler).broadcastConsultationFinished(eq(88L), any(LocalDateTime.class));
        verify(realtimeNotificationService).notifyPatientAppointmentCompleted(3L, 101L, 88L);
    }

    @Test
    void finishConsultation_rejectsWhenMedicalRecordMissing() {
        Consultation c = new Consultation();
        c.setId(91L);
        c.setAppointmentId(102L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");

        when(consultationMapper.selectById(91L)).thenReturn(c);
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.finishConsultation(91L, 7L));

        assertEquals(ErrorCode.MEDICAL_RECORD_REQUIRED.getCode(), ex.getCode());
        verify(consultationMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(wsHandler, never()).broadcastConsultationFinished(any(), any());
    }

    @Test
    void finishConsultation_rejectsWhenMedicalRecordContentBlank() {
        Consultation c = new Consultation();
        c.setId(92L);
        c.setAppointmentId(103L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");

        MedicalRecord emptyMr = new MedicalRecord();
        emptyMr.setId(502L);
        emptyMr.setAppointmentId(103L);
        emptyMr.setChiefComplaint("   ");
        emptyMr.setDiagnosis("");

        when(consultationMapper.selectById(92L)).thenReturn(c);
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(emptyMr));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.finishConsultation(92L, 7L));

        assertEquals(ErrorCode.MEDICAL_RECORD_REQUIRED.getCode(), ex.getCode());
        verify(consultationMapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void finishConsultation_rejectsAlreadyCompletedWithoutBroadcast() {
        Consultation c = new Consultation();
        c.setId(89L);
        c.setDoctorId(7L);
        c.setStatus("COMPLETED");

        when(consultationMapper.selectById(89L)).thenReturn(c);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.finishConsultation(89L, 7L));

        assertEquals(ErrorCode.CONSULTATION_FINISHED.getCode(), ex.getCode());
        verify(wsHandler, never()).broadcastConsultationFinished(any(), any());
    }

    @Test
    void finishConsultation_rejectsUnauthorizedDoctorWithoutBroadcast() {
        Consultation c = new Consultation();
        c.setId(90L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");

        when(consultationMapper.selectById(90L)).thenReturn(c);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.finishConsultation(90L, 99L));

        assertEquals(ErrorCode.CONSULTATION_NOT_FOUND.getCode(), ex.getCode());
        verify(wsHandler, never()).broadcastConsultationFinished(any(), any());
    }

    @Test
    void listByDoctor_fillsPatientAndAppointmentInfoAndFiltersByDate() {
        LocalDate targetDate = LocalDate.of(2026, 12, 14);

        Appointment matched = new Appointment();
        matched.setId(40L);
        matched.setAppointmentDate(targetDate);
        matched.setPeriod("AM");

        Consultation c1 = new Consultation();
        c1.setId(18L);
        c1.setAppointmentId(40L);
        c1.setDoctorId(7L);
        c1.setPatientId(1L);
        c1.setStatus("IN_PROGRESS");

        Page<Consultation> pageResult = new Page<>(1, 20, 1);
        pageResult.setRecords(List.of(c1));

        Patient p1 = new Patient();
        p1.setId(1L);
        p1.setName("张小明");
        p1.setGender(1);
        p1.setAge(28);

        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(matched));
        when(consultationMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(pageResult);
        when(patientMapper.selectBatchIds(any())).thenReturn(List.of(p1));
        when(appointmentMapper.selectBatchIds(any())).thenReturn(List.of(matched));

        Page<Consultation> res = consultationService.listByDoctor(7L, targetDate, 1, 20);

        assertEquals(1, res.getRecords().size());
        Consultation item = res.getRecords().get(0);
        assertEquals("张小明", item.getPatientName());
        assertEquals(1, item.getPatientGender());
        assertEquals(28, item.getPatientAge());
        assertEquals(targetDate, item.getAppointmentDate());
        assertEquals("AM", item.getAppointmentPeriod());
    }

    @Test
    void listByDoctor_returnsEmptyPageImmediatelyWhenNoAppointmentMatchesDate() {
        LocalDate targetDate = LocalDate.of(2026, 12, 30);
        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        Page<Consultation> res = consultationService.listByDoctor(7L, targetDate, 1, 20);

        assertEquals(0, res.getTotal());
        assertTrue(res.getRecords().isEmpty());
        verify(consultationMapper, never()).selectPage(any(), any());
    }

    @Test
    void listByDoctor_fallsBackToMaskedPhoneWhenPatientNameBlank() {
        Consultation c1 = new Consultation();
        c1.setId(19L);
        c1.setAppointmentId(41L);
        c1.setDoctorId(7L);
        c1.setPatientId(2L);

        Page<Consultation> pageResult = new Page<>(1, 20, 1);
        pageResult.setRecords(List.of(c1));

        Patient p2 = new Patient();
        p2.setId(2L);
        p2.setName(null);
        p2.setPhone("13800138000");

        when(consultationMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(pageResult);
        when(patientMapper.selectBatchIds(any())).thenReturn(List.of(p2));
        when(appointmentMapper.selectBatchIds(any())).thenReturn(Collections.emptyList());

        Page<Consultation> res = consultationService.listByDoctor(7L, null, 1, 20);

        assertEquals("用户138****8000", res.getRecords().get(0).getPatientName());
        assertNull(res.getRecords().get(0).getPatientGender());
        assertNull(res.getRecords().get(0).getPatientAge());
    }

    @Test
    void sendMessage_allowsPureImageMessageAndBroadcasts() {
        Consultation c = new Consultation();
        c.setId(50L);
        c.setPatientId(3L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");

        Patient p = new Patient();
        p.setId(3L);
        p.setName("张小明");

        when(consultationMapper.selectById(50L)).thenReturn(c);
        when(patientMapper.selectById(3L)).thenReturn(p);

        ChatMessage msg = consultationService.sendMessage(
                50L, 3L, "PATIENT", "   ", "/uploads/consultations/202612/report.png");

        assertNull(msg.getContent());
        assertEquals("/uploads/consultations/202612/report.png", msg.getImageUrl());
        assertEquals("张小明", msg.getSenderName());
        verify(chatMessageMapper).insert(msg);
        verify(wsHandler).broadcastMessage(msg);
    }

    @Test
    void sendMessage_allowsTextAndImageTogether() {
        Consultation c = new Consultation();
        c.setId(51L);
        c.setPatientId(3L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");

        when(consultationMapper.selectById(51L)).thenReturn(c);

        ChatMessage msg = consultationService.sendMessage(
                51L, 7L, "DOCTOR", " 请看示意图 ", "/uploads/consultations/202612/guide.jpg");

        assertEquals("请看示意图", msg.getContent());
        assertEquals("/uploads/consultations/202612/guide.jpg", msg.getImageUrl());
        verify(chatMessageMapper).insert(msg);
        verify(wsHandler).broadcastMessage(msg);
    }

    @Test
    void sendMessage_rejectsWhenBothContentAndImageBlank() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.sendMessage(50L, 3L, "PATIENT", "  ", " "));

        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(chatMessageMapper, never()).insert(any(ChatMessage.class));
        verify(wsHandler, never()).broadcastMessage(any());
    }

    @Test
    void sendMessage_rejectsExternalImageUrl() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> consultationService.sendMessage(50L, 3L, "PATIENT", "看图", "https://evil.example/x.png"));

        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(chatMessageMapper, never()).insert(any(ChatMessage.class));
        verify(wsHandler, never()).broadcastMessage(any());
    }

    @Test
    void listByPatient_enrichesDoctorDeptAppointmentMedicalRecordAndPrescriptions() {
        Consultation c1 = new Consultation();
        c1.setId(15L);
        c1.setAppointmentId(35L);
        c1.setPatientId(3L);
        c1.setDoctorId(7L);
        c1.setStatus("COMPLETED");

        Consultation c2 = new Consultation();
        c2.setId(17L);
        c2.setAppointmentId(38L);
        c2.setPatientId(3L);
        c2.setDoctorId(7L);
        c2.setStatus("IN_PROGRESS");

        Page<Consultation> pageResult = new Page<>(1, 8, 2);
        pageResult.setRecords(List.of(c1, c2));

        Doctor doc = new Doctor();
        doc.setId(7L);
        doc.setName("高峰");
        doc.setTitle("主任医师");
        doc.setDeptId(3L);
        doc.setAvatar("/uploads/doc7.png");

        Department dept = new Department();
        dept.setId(3L);
        dept.setName("呼吸内科");

        Appointment a1 = new Appointment();
        a1.setId(35L);
        a1.setAppointmentDate(LocalDate.of(2026, 12, 14));
        a1.setPeriod("AM");

        Appointment a2 = new Appointment();
        a2.setId(38L);
        a2.setAppointmentDate(LocalDate.of(2026, 12, 14));
        a2.setPeriod("PM");

        MedicalRecord mr1 = new MedicalRecord();
        mr1.setId(501L);
        mr1.setAppointmentId(35L);
        mr1.setChiefComplaint("咳嗽伴咽痛3天");
        mr1.setDiagnosis("急性上呼吸道感染");

        Prescription rx1 = new Prescription();
        rx1.setId(901L);
        rx1.setRecordId(501L);
        Prescription rx2 = new Prescription();
        rx2.setId(902L);
        rx2.setRecordId(501L);

        when(consultationMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(pageResult);
        when(doctorMapper.selectBatchIds(any())).thenReturn(List.of(doc));
        when(departmentCacheService.getAllDepartments()).thenReturn(List.of(dept));
        when(appointmentMapper.selectBatchIds(any())).thenReturn(List.of(a1, a2));
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(mr1));
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(rx1, rx2));

        Page<Consultation> res = consultationService.listByPatient(3L, 1, 8);

        assertEquals(2, res.getRecords().size());
        Consultation first = res.getRecords().get(0);
        assertEquals("高峰", first.getDoctorName());
        assertEquals("主任医师", first.getDoctorTitle());
        assertEquals("呼吸内科", first.getDepartmentName());
        assertEquals(LocalDate.of(2026, 12, 14), first.getAppointmentDate());
        assertEquals("AM", first.getAppointmentPeriod());
        assertTrue(Boolean.TRUE.equals(first.getHasMedicalRecord()));
        assertEquals("咳嗽伴咽痛3天", first.getChiefComplaint());
        assertEquals("急性上呼吸道感染", first.getDiagnosis());
        assertEquals(2, first.getPrescriptionCount());

        Consultation second = res.getRecords().get(1);
        assertFalse(Boolean.TRUE.equals(second.getHasMedicalRecord()));
        assertEquals(0, second.getPrescriptionCount());
        assertNull(second.getDiagnosis());
    }

    @Test
    void listByPatient_filtersByKeywordMatchingDiagnosisOrDoctorName() {
        Doctor doc = new Doctor();
        doc.setId(7L);
        doc.setDeptId(3L);
        doc.setName("高峰");

        Appointment appt = new Appointment();
        appt.setId(35L);
        appt.setAppointmentDate(LocalDate.of(2026, 12, 14));
        appt.setPeriod("AM");

        MedicalRecord mrMatch = new MedicalRecord();
        mrMatch.setId(501L);
        mrMatch.setAppointmentId(35L);
        mrMatch.setDiagnosis("急性支气管炎");

        Consultation c = new Consultation();
        c.setId(15L);
        c.setAppointmentId(35L);
        c.setPatientId(3L);
        c.setDoctorId(7L);
        c.setStatus("COMPLETED");

        Page<Consultation> pageResult = new Page<>(1, 8, 1);
        pageResult.setRecords(List.of(c));

        when(doctorMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(doc))       // deptId filter
                .thenReturn(Collections.emptyList()); // keyword doctor name miss
        when(appointmentMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(appt));
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(mrMatch))   // keyword diagnosis hit
                .thenReturn(List.of(mrMatch));  // enrich
        when(consultationMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(pageResult);
        when(doctorMapper.selectBatchIds(any())).thenReturn(List.of(doc));
        when(departmentCacheService.getAllDepartments()).thenReturn(Collections.emptyList());
        when(appointmentMapper.selectBatchIds(any())).thenReturn(List.of(appt));
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        Page<Consultation> res = consultationService.listByPatient(
                3L, "COMPLETED", "支气管炎", 3L,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 1, 8);

        assertEquals(1, res.getTotal());
        assertEquals("急性支气管炎", res.getRecords().get(0).getDiagnosis());
        verify(consultationMapper).selectPage(any(Page.class), any(LambdaQueryWrapper.class));
    }

    @Test
    void listByPatient_returnsEmptyPageImmediatelyWhenKeywordMatchesNothing() {
        when(doctorMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        Page<Consultation> res = consultationService.listByPatient(
                3L, null, "不存在的诊断", null, null, null, 1, 8);

        assertEquals(0, res.getTotal());
        assertTrue(res.getRecords().isEmpty());
        verify(consultationMapper, never()).selectPage(any(), any());
    }

    @Test
    void listByPatient_rejectsInvalidDateRange() {
        BusinessException ex = assertThrows(BusinessException.class, () ->
                consultationService.listByPatient(
                        3L, null, null, null,
                        LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 10), 1, 8));

        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("开始日期不能晚于结束日期"));
        verify(consultationMapper, never()).selectPage(any(), any());
    }
}
