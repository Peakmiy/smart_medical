package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.websocket.NotificationWebSocketHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RealtimeNotificationServiceImplTest {

    @Mock
    private NotificationWebSocketHandler notificationHandler;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private DoctorMapper doctorMapper;

    @InjectMocks
    private RealtimeNotificationServiceImpl service;

    @Test
    void notifyDoctorAppointmentPaid_pushesEventToDoctorChannel() {
        Patient p = new Patient();
        p.setId(3L);
        p.setName("张三");
        when(patientMapper.selectById(3L)).thenReturn(p);

        Appointment appt = new Appointment();
        appt.setId(201L);
        appt.setPatientId(3L);
        appt.setDoctorId(7L);
        appt.setAppointmentDate(LocalDate.of(2026, 12, 15));
        appt.setPeriod("AM");

        service.notifyDoctorAppointmentPaid(appt);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(notificationHandler).pushToUser(eq(AuthContext.ROLE_DOCTOR), eq(7L), captor.capture());

        Map<String, Object> payload = captor.getValue();
        assertEquals("NOTIFICATION", payload.get("type"));
        assertEquals("APPOINTMENT_PAID", payload.get("event"));
        assertEquals(201L, payload.get("appointmentId"));
        assertTrue(String.valueOf(payload.get("message")).contains("张三"));
    }

    @Test
    void notifyPatientAppointmentConfirmed_pushesEventToPatientChannel() {
        Doctor d = new Doctor();
        d.setId(7L);
        d.setName("林浩");
        when(doctorMapper.selectById(7L)).thenReturn(d);

        Appointment appt = new Appointment();
        appt.setId(202L);
        appt.setPatientId(3L);
        appt.setDoctorId(7L);

        service.notifyPatientAppointmentConfirmed(appt);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(notificationHandler).pushToUser(eq(AuthContext.ROLE_PATIENT), eq(3L), captor.capture());

        Map<String, Object> payload = captor.getValue();
        assertEquals("APPOINTMENT_CONFIRMED", payload.get("event"));
        assertEquals(202L, payload.get("appointmentId"));
        assertTrue(String.valueOf(payload.get("message")).contains("林浩医生"));
    }
}
