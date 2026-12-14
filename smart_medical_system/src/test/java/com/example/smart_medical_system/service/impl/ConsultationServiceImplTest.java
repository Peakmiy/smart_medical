package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Consultation;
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

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
}
