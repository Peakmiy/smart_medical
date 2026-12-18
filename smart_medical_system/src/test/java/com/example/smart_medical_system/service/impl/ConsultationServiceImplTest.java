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
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ChatMessageMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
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
    }

    @Test
    void finishConsultation_updatesStatusAndBroadcastsFinishedEvent() {
        Consultation c = new Consultation();
        c.setId(88L);
        c.setAppointmentId(101L);
        c.setDoctorId(7L);
        c.setPatientId(3L);
        c.setStatus("IN_PROGRESS");

        when(consultationMapper.selectById(88L)).thenReturn(c);
        when(consultationMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(appointmentMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        consultationService.finishConsultation(88L, 7L);

        verify(consultationMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(appointmentMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        verify(wsHandler).broadcastConsultationFinished(eq(88L), any(LocalDateTime.class));
        verify(realtimeNotificationService).notifyPatientAppointmentCompleted(3L, 101L, 88L);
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
}
