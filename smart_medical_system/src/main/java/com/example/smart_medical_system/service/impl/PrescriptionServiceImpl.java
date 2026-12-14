package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.service.PrescriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PrescriptionServiceImpl implements PrescriptionService {
    private final PrescriptionMapper prescriptionMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicineMapper medicineMapper;

    @Override
    public Prescription create(Long doctorId, PrescriptionRequest req) {
        MedicalRecord mr = medicalRecordMapper.selectById(req.getRecordId());
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        if (!Objects.equals(mr.getDoctorId(), doctorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限为其他医生的病历开具处方");
        }
        if (req.getMedicineId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择药品");
        }
        Medicine medicine = medicineMapper.selectById(req.getMedicineId());
        if (medicine == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "所选药品不存在");
        }
        if (req.getDays() == null || req.getDays() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用药天数必须大于 0");
        }

        Prescription p = new Prescription();
        p.setRecordId(req.getRecordId());
        p.setMedicineId(medicine.getId());
        // 以药品库为准填充名称与规格，避免前端漏传或篡改
        p.setMedicineName(medicine.getName());
        p.setSpecification(medicine.getSpecification());
        p.setDosage(req.getDosage());
        p.setUsageMethod(req.getUsageMethod());
        p.setDays(req.getDays());
        p.setNotes(req.getNotes());
        prescriptionMapper.insert(p);
        return p;
    }

    @Override
    public List<Prescription> getByRecordId(Long recordId, Long currentUserId, String currentRole) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(currentRole) && Objects.equals(mr.getPatientId(), currentUserId))
                || (AuthContext.ROLE_DOCTOR.equals(currentRole) && Objects.equals(mr.getDoctorId(), currentUserId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限查看该处方");
        }
        return prescriptionMapper.selectList(
                new LambdaQueryWrapper<Prescription>().eq(Prescription::getRecordId, recordId));
    }
}
