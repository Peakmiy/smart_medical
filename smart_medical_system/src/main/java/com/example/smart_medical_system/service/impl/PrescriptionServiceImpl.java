package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.service.PrescriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PrescriptionServiceImpl implements PrescriptionService {
    private final PrescriptionMapper prescriptionMapper;

    @Override
    public Prescription create(PrescriptionRequest req) {
        Prescription p = new Prescription();
        p.setRecordId(req.getRecordId());
        p.setMedicineId(req.getMedicineId());
        p.setMedicineName(req.getMedicineName());
        p.setSpecification(req.getSpecification());
        p.setDosage(req.getDosage());
        p.setUsageMethod(req.getUsageMethod());
        p.setDays(req.getDays());
        p.setNotes(req.getNotes());
        prescriptionMapper.insert(p);
        return p;
    }

    @Override
    public List<Prescription> getByRecordId(Long recordId) {
        return prescriptionMapper.selectList(
                new LambdaQueryWrapper<Prescription>().eq(Prescription::getRecordId, recordId));
    }
}
