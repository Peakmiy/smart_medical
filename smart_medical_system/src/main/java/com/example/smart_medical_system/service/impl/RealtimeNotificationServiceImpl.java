package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.enums.PrescriptionOrderStatus;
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

    @Override
    public void notifyPatientScheduleSuspended(Appointment appointment, String reason, boolean refunded) {
        if (appointment == null || appointment.getPatientId() == null) return;
        String doctorName = resolveDoctorName(appointment.getDoctorId());
        String periodText = formatPeriod(appointment.getPeriod());
        String reasonPart = (reason != null && !reason.isBlank()) ? "（原因：" + reason.trim() + "）" : "";
        String refundPart = refunded ? "，挂号费已自动原路退回" : "";
        String message = String.format(
                "您预约的 %s %s %s 门诊已停诊%s，预约已自动取消%s，请按需重新预约",
                appointment.getAppointmentDate(), periodText, doctorName, reasonPart, refundPart
        );
        Map<String, Object> payload = buildEvent(
                "SCHEDULE_SUSPENDED",
                appointment.getId(),
                null,
                AppointmentStatus.CANCELLED.getCode(),
                "门诊停诊通知",
                message
        );
        if (appointment.getScheduleId() != null) {
            payload.put("scheduleId", appointment.getScheduleId());
        }
        pushAfterCommit(AuthContext.ROLE_PATIENT, appointment.getPatientId(), payload);
    }

    @Override
    public void notifyDoctorScheduleSuspended(Schedule schedule, int cancelledCount, int refundedCount, String reason) {
        if (schedule == null || schedule.getDoctorId() == null) return;
        String periodText = formatPeriod(schedule.getPeriod());
        String reasonPart = (reason != null && !reason.isBlank()) ? "（原因：" + reason.trim() + "）" : "";
        String impactPart = cancelledCount > 0
                ? String.format("，已自动取消 %d 条未开诊预约（含退款 %d 条）", cancelledCount, refundedCount)
                : "";
        String message = String.format(
                "您 %s %s 的门诊排班已被设为停诊%s%s",
                schedule.getScheduleDate(), periodText, reasonPart, impactPart
        );
        Map<String, Object> payload = buildEvent(
                "SCHEDULE_SUSPENDED",
                null,
                null,
                "SUSPENDED",
                "排班已停诊",
                message
        );
        if (schedule.getId() != null) {
            payload.put("scheduleId", schedule.getId());
        }
        pushAfterCommit(AuthContext.ROLE_DOCTOR, schedule.getDoctorId(), payload);
    }

    @Override
    public void notifyDoctorScheduleUpdated(Schedule schedule, String summary) {
        if (schedule == null || schedule.getDoctorId() == null) return;
        String periodText = formatPeriod(schedule.getPeriod());
        String detail = (summary != null && !summary.isBlank()) ? summary.trim() : "排班信息已由管理员更新";
        String message = String.format(
                "您 %s %s 的门诊排班已更新：%s",
                schedule.getScheduleDate(), periodText, detail
        );
        Map<String, Object> payload = buildEvent(
                "SCHEDULE_UPDATED",
                null,
                null,
                Integer.valueOf(1).equals(schedule.getStatus()) ? "ACTIVE" : "SUSPENDED",
                "排班变更通知",
                message
        );
        if (schedule.getId() != null) {
            payload.put("scheduleId", schedule.getId());
        }
        pushAfterCommit(AuthContext.ROLE_DOCTOR, schedule.getDoctorId(), payload);
    }

    @Override
    public void notifyPatientPrescriptionDispensed(PrescriptionOrder order) {
        if (order == null || order.getPatientId() == null) return;
        String codePart = (order.getPickupCode() != null && !order.getPickupCode().isBlank())
                ? "（取药码 " + order.getPickupCode() + "）"
                : "";
        Map<String, Object> payload = buildEvent(
                "PRESCRIPTION_DISPENSED",
                order.getAppointmentId(),
                null,
                PrescriptionOrderStatus.DISPENSED.getCode(),
                "处方已完成发药",
                String.format("您的处方单%s已由药房核销发药，请按医嘱规范用药", codePart)
        );
        if (order.getRecordId() != null) {
            payload.put("recordId", order.getRecordId());
        }
        if (order.getId() != null) {
            payload.put("orderId", order.getId());
        }
        pushAfterCommit(AuthContext.ROLE_PATIENT, order.getPatientId(), payload);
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
