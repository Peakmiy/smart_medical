package com.example.smart_medical_system.service;

import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import com.example.smart_medical_system.entity.Schedule;

/**
 * 医患业务状态实时事件通知服务（基于 WebSocket /ws/notifications，事务提交后异步语义推送）。
 */
public interface RealtimeNotificationService {

    void notifyDoctorAppointmentCreated(Appointment appointment);

    void notifyDoctorAppointmentPaid(Appointment appointment);

    void notifyDoctorAppointmentCancelled(Appointment appointment);

    void notifyPatientAppointmentConfirmed(Appointment appointment);

    void notifyPatientAppointmentCompleted(Long patientId, Long appointmentId, Long consultationId);

    void notifyPatientScheduleSuspended(Appointment appointment, String reason, boolean refunded);

    void notifyDoctorScheduleSuspended(Schedule schedule, int cancelledCount, int refundedCount, String reason);

    void notifyDoctorScheduleUpdated(Schedule schedule, String summary);

    void notifyPatientPrescriptionDispensed(PrescriptionOrder order);
}
