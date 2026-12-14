package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.websocket.NotificationWebSocketHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class RealtimeNotificationServiceImpl implements RealtimeNotificationService {

    private final NotificationWebSocketHandler notificationHandler;
    private final PatientMapper patientMapper;
    private final DoctorMapper doctorMapper;

    @Override
    public void notifyDoctorAppointmentCreated(Appointment appointment) {
        if (appointment == null || appointment.getDoctorId() == null) return;
        String patientName = resolvePatientName(appointment.getPatientId());
        String periodText = formatPeriod(appointment.getPeriod());
        Map<String, Object> payload = buildEvent(
                "APPOINTMENT_CREATED",
                appointment.getId(),
                null,
                AppointmentStatus.UNPAID.getCode(),
                "收到新的挂号预约",
                String.format("患者 %s 预约了 %s %s 门诊（待支付）", patientName, appointment.getAppointmentDate(), periodText)
        );
        pushAfterCommit(AuthContext.ROLE_DOCTOR, appointment.getDoctorId(), payload);
    }

    @Override
    public void notifyDoctorAppointmentPaid(Appointment appointment) {
        if (appointment == null || appointment.getDoctorId() == null) return;
        String patientName = resolvePatientName(appointment.getPatientId());
        String periodText = formatPeriod(appointment.getPeriod());
        Map<String, Object> payload = buildEvent(
                "APPOINTMENT_PAID",
                appointment.getId(),
                null,
                AppointmentStatus.PAID.getCode(),
                "患者已完成挂号支付",
                String.format("患者 %s 已支付 %s %s 门诊预约，请及时确认接诊", patientName, appointment.getAppointmentDate(), periodText)
        );
        pushAfterCommit(AuthContext.ROLE_DOCTOR, appointment.getDoctorId(), payload);
    }

    @Override
    public void notifyDoctorAppointmentCancelled(Appointment appointment) {
        if (appointment == null || appointment.getDoctorId() == null) return;
        String patientName = resolvePatientName(appointment.getPatientId());
        String periodText = formatPeriod(appointment.getPeriod());
        Map<String, Object> payload = buildEvent(
                "APPOINTMENT_CANCELLED",
                appointment.getId(),
                null,
                AppointmentStatus.CANCELLED.getCode(),
                "预约状态变更",
                String.format("患者 %s 的 %s %s 门诊预约已取消，号源已释放", patientName, appointment.getAppointmentDate(), periodText)
        );
        pushAfterCommit(AuthContext.ROLE_DOCTOR, appointment.getDoctorId(), payload);
    }

    @Override
    public void notifyPatientAppointmentConfirmed(Appointment appointment) {
        if (appointment == null || appointment.getPatientId() == null) return;
        String doctorName = resolveDoctorName(appointment.getDoctorId());
        Map<String, Object> payload = buildEvent(
                "APPOINTMENT_CONFIRMED",
                appointment.getId(),
                null,
                AppointmentStatus.IN_PROGRESS.getCode(),
                "医生已确认接诊",
                String.format("%s已确认接诊，点击立即进入在线问诊", doctorName)
        );
        pushAfterCommit(AuthContext.ROLE_PATIENT, appointment.getPatientId(), payload);
    }

    @Override
    public void notifyPatientAppointmentCompleted(Long patientId, Long appointmentId, Long consultationId) {
        if (patientId == null) return;
        Map<String, Object> payload = buildEvent(
                "APPOINTMENT_COMPLETED",
                appointmentId,
                consultationId,
                AppointmentStatus.COMPLETED.getCode(),
                "本次问诊已完成",
                "医生已结束本次问诊，您可以点击查看电子病历与处方"
        );
        pushAfterCommit(AuthContext.ROLE_PATIENT, patientId, payload);
    }

    private void pushAfterCommit(String role, Long userId, Map<String, Object> payload) {
        Runnable task = () -> {
            try {
                notificationHandler.pushToUser(role, userId, payload);
            } catch (Exception e) {
                log.warn("Push realtime notification failed | role={} | userId={} | err={}", role, userId, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private Map<String, Object> buildEvent(String event, Long appointmentId, Long consultationId,
                                           String status, String title, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "NOTIFICATION");
        payload.put("event", event);
        if (appointmentId != null) {
            payload.put("appointmentId", appointmentId);
        }
        if (consultationId != null) {
            payload.put("consultationId", consultationId);
        }
        payload.put("status", status);
        payload.put("title", title);
        payload.put("message", message);
        payload.put("timestamp", LocalDateTime.now().toString());
        return payload;
    }

    private String resolvePatientName(Long patientId) {
        if (patientId == null) return "患者";
        try {
            Patient p = patientMapper.selectById(patientId);
            if (p != null && p.getName() != null && !p.getName().isBlank()) {
                return p.getName().trim();
            }
        } catch (Exception ignored) {
        }
        return "患者 #" + patientId;
    }

    private String resolveDoctorName(Long doctorId) {
        if (doctorId == null) return "接诊医生";
        try {
            Doctor d = doctorMapper.selectById(doctorId);
            if (d != null && d.getName() != null && !d.getName().isBlank()) {
                String name = d.getName().trim();
                return name.endsWith("医生") ? name : name + "医生";
            }
        } catch (Exception ignored) {
        }
        return "接诊医生";
    }

    private String formatPeriod(String period) {
        return PeriodEnum.formatLabel(period);
    }
}
