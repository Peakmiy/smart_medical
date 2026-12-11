package com.example.smart_medical_system.service;

import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.Prescription;

import java.util.List;

public interface PrescriptionService {

    Prescription create(Long doctorId, PrescriptionRequest req);

    List<Prescription> getByRecordId(Long recordId, Long currentUserId, String currentRole);
}
