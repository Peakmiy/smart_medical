package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.AppointmentConfigVO;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentVO;
import com.example.smart_medical_system.entity.Appointment;

import java.time.LocalDate;

public interface AppointmentService {

    Appointment create(Long patientId, AppointmentCreateRequest req);

    void pay(Long appointmentId, Long patientId);

    Appointment pay(Long appointmentId, Long patientId, String payMethod);

    void cancel(Long appointmentId, Long patientId);

    Page<Appointment> listByPatient(Long patientId, String status, int page, int size);

    Page<Appointment> listByPatient(Long patientId, String status, String doctorName, Long deptId,
                                    LocalDate startDate, LocalDate endDate, int page, int size);

    Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, int page, int size);

    Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, String doctorName, Long deptId,
                                                LocalDate startDate, LocalDate endDate, int page, int size);

    Page<Appointment> listByDoctor(Long doctorId, String status, int page, int size);

    Page<Appointment> listByDoctor(Long doctorId, String status, LocalDate appointmentDate, int page, int size);

    void confirmAppointment(Long appointmentId, Long doctorId);

    Appointment getById(Long id);

    AppointmentVO getDetailById(Long id, Long currentUserId, String currentRole);

    /**
     * 若指定预约单仍处于 UNPAID 且已超过支付时限，则原子取消并释放号源与排班缓存。
     */
    boolean cancelIfExpired(Long appointmentId);

    /**
     * 数据库兜底扫描并取消所有超时未支付预约单，返回本次实际释放数量。
     */
    int cancelExpiredInDatabase();

    /**
     * 获取预约公开配置（未支付超时分钟数等）。
     */
    AppointmentConfigVO getConfig();
}
