package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.enums.PayMethod;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者预约列表返回视图对象，包含医生姓名、头像和科室名称。
 */
@Data
public class AppointmentVO {
    private Long id;
    private Long patientId;
    private Long doctorId;
    private Long scheduleId;
    private LocalDate appointmentDate;
    private String period;
    private String status;
    private BigDecimal fee;
    private String payMethod;
    private String payMethodLabel;
    private String payTradeNo;
    private String refundStatus;
    private LocalDateTime refundTime;
    private String cancelReason;
    private LocalDateTime createTime;
    private LocalDateTime payTime;
    private LocalDateTime payExpireTime;
    private String doctorName;
    private String doctorTitle;
    private String doctorAvatar;
    private String departmentName;

    public static AppointmentVO from(Appointment a, String doctorName, String doctorTitle, String departmentName) {
        return from(a, doctorName, doctorTitle, departmentName, null, null);
    }

    public static AppointmentVO from(Appointment a, String doctorName, String doctorTitle, String departmentName,
                                     LocalDateTime payExpireTime) {
        return from(a, doctorName, doctorTitle, departmentName, payExpireTime, null);
    }

    public static AppointmentVO from(Appointment a, String doctorName, String doctorTitle, String departmentName,
                                     LocalDateTime payExpireTime, String doctorAvatar) {
        AppointmentVO vo = new AppointmentVO();
        vo.setId(a.getId());
        vo.setPatientId(a.getPatientId());
        vo.setDoctorId(a.getDoctorId());
        vo.setScheduleId(a.getScheduleId());
        vo.setAppointmentDate(a.getAppointmentDate());
        vo.setPeriod(a.getPeriod());
        vo.setStatus(a.getStatus());
        vo.setFee(a.getFee());
        vo.setPayMethod(a.getPayMethod());
        vo.setPayMethodLabel(PayMethod.formatLabel(a.getPayMethod()));
        vo.setPayTradeNo(a.getPayTradeNo());
        vo.setRefundStatus(a.getRefundStatus());
        vo.setRefundTime(a.getRefundTime());
        vo.setCancelReason(a.getCancelReason());
        vo.setCreateTime(a.getCreateTime());
        vo.setPayTime(a.getPayTime());
        vo.setPayExpireTime(payExpireTime);
        vo.setDoctorName(doctorName);
        vo.setDoctorTitle(doctorTitle);
        vo.setDoctorAvatar(doctorAvatar);
        vo.setDepartmentName(departmentName);
        return vo;
    }
}
