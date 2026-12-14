package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.MedicalRecordRequest;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.service.MedicalRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MedicalRecordServiceImpl implements MedicalRecordService {
    private final MedicalRecordMapper medicalRecordMapper;
    private final AppointmentMapper appointmentMapper;

    @Override
    public MedicalRecord getByAppointmentId(Long appointmentId, Long currentUserId, String currentRole) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(currentRole) && Objects.equals(appt.getPatientId(), currentUserId))
                || (AuthContext.ROLE_DOCTOR.equals(currentRole) && Objects.equals(appt.getDoctorId(), currentUserId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限查看该电子病历");
        }
        List<MedicalRecord> list = medicalRecordMapper.selectList(
                new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getAppointmentId, appointmentId)
                        .orderByDesc(MedicalRecord::getCreateTime));
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public MedicalRecord create(Long doctorId, MedicalRecordRequest req) {
        Appointment appt = appointmentMapper.selectById(req.getAppointmentId());
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        if (!Objects.equals(appt.getDoctorId(), doctorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限为其他医生的预约创建病历");
        }
        if (!AppointmentStatus.canWriteMedicalRecord(appt.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅就诊中或已完成的预约可填写病历");
        }
        Long exists = medicalRecordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getAppointmentId, req.getAppointmentId()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该预约已存在病历，请使用编辑更新");
        }
        MedicalRecord mr = new MedicalRecord();
        mr.setAppointmentId(req.getAppointmentId());
        mr.setPatientId(appt.getPatientId());
        mr.setDoctorId(doctorId);
        mr.setChiefComplaint(req.getChiefComplaint());
        mr.setPresentIllness(req.getPresentIllness());
        mr.setPastHistory(req.getPastHistory());
        mr.setDiagnosis(req.getDiagnosis());
        mr.setAdvice(req.getAdvice());
        medicalRecordMapper.insert(mr);
        return mr;
    }

    @Override
    public void update(Long id, Long doctorId, MedicalRecordRequest req) {
        MedicalRecord mr = medicalRecordMapper.selectById(id);
        if (mr == null || !Objects.equals(mr.getDoctorId(), doctorId)) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        if (mr.getCreateTime() != null) {
            LocalDateTime window = mr.getCreateTime().plusHours(24);
            if (LocalDateTime.now().isAfter(window)) {
                throw new BusinessException(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED);
            }
        }
        mr.setChiefComplaint(req.getChiefComplaint());
        mr.setPresentIllness(req.getPresentIllness());
        mr.setPastHistory(req.getPastHistory());
        mr.setDiagnosis(req.getDiagnosis());
        mr.setAdvice(req.getAdvice());
        medicalRecordMapper.updateById(mr);
    }
}
