package com.example.smart_medical_system.service;

import com.example.smart_medical_system.dto.MedicalRecordRequest;
import com.example.smart_medical_system.entity.MedicalRecord;

public interface MedicalRecordService {

    MedicalRecord getByAppointmentId(Long appointmentId, Long currentUserId, String currentRole);

    MedicalRecord create(Long doctorId, MedicalRecordRequest req);

    void update(Long id, Long doctorId, MedicalRecordRequest req);
}
