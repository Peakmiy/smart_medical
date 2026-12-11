package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentVO;
import com.example.smart_medical_system.entity.Appointment;

public interface AppointmentService {

    Appointment create(Long patientId, AppointmentCreateRequest req);

    void pay(Long appointmentId, Long patientId);

    void cancel(Long appointmentId, Long patientId);

    Page<Appointment> listByPatient(Long patientId, String status, int page, int size);

    Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, int page, int size);

    Page<Appointment> listByDoctor(Long doctorId, String status, int page, int size);

    void confirmAppointment(Long appointmentId, Long doctorId);

    Appointment getById(Long id);

    AppointmentVO getDetailById(Long id, Long currentUserId, String currentRole);
}
