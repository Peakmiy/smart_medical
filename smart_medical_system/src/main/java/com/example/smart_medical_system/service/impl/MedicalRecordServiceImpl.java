package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.MedicalRecordRequest;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.service.MedicalRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MedicalRecordServiceImpl implements MedicalRecordService {
    private final MedicalRecordMapper medicalRecordMapper;
    private final AppointmentMapper appointmentMapper;

    @Override
    public MedicalRecord getByAppointmentId(Long appointmentId) {
        // 一个预约理论上只对应一条病历；即使有历史脏数据也取最新一条，避免 TooManyResultsException
        List<MedicalRecord> list = medicalRecordMapper.selectList(
                new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getAppointmentId, appointmentId)
                        .orderByDesc(MedicalRecord::getCreateTime));
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public MedicalRecord create(Long doctorId, MedicalRecordRequest req) {
        // 根据 appointmentId 反查 patientId，避免病历表 patient_id 为 NULL 导致患者查不到
        Appointment appt = appointmentMapper.selectById(req.getAppointmentId());
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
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
        if (mr == null || !mr.getDoctorId().equals(doctorId))
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        LocalDateTime window = mr.getCreateTime().plusHours(24);
        if (LocalDateTime.now().isAfter(window))
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED);
        mr.setChiefComplaint(req.getChiefComplaint());
        mr.setPresentIllness(req.getPresentIllness());
        mr.setPastHistory(req.getPastHistory());
        mr.setDiagnosis(req.getDiagnosis());
        mr.setAdvice(req.getAdvice());
        medicalRecordMapper.updateById(mr);
    }
}
