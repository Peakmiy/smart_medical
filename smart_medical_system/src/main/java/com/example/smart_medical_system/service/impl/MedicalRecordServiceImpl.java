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

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MedicalRecordServiceImpl implements MedicalRecordService {
    public static final int EDIT_WINDOW_HOURS = 24;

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
        if (list.isEmpty()) {
            return null;
        }
        MedicalRecord record = list.get(0);
        fillEditWindow(record);
        return record;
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
        validateRecordContent(req);
        Long exists = medicalRecordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getAppointmentId, req.getAppointmentId()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该预约已存在病历，请使用编辑更新");
        }
        MedicalRecord mr = new MedicalRecord();
        mr.setAppointmentId(req.getAppointmentId());
        mr.setPatientId(appt.getPatientId());
        mr.setDoctorId(doctorId);
        mr.setChiefComplaint(trimToNull(req.getChiefComplaint()));
        mr.setPresentIllness(trimToNull(req.getPresentIllness()));
        mr.setPastHistory(trimToNull(req.getPastHistory()));
        mr.setDiagnosis(trimToNull(req.getDiagnosis()));
        mr.setAdvice(trimToNull(req.getAdvice()));
        medicalRecordMapper.insert(mr);
        if (mr.getCreateTime() == null) {
            mr.setCreateTime(LocalDateTime.now());
        }
        fillEditWindow(mr);
        return mr;
    }

    @Override
    public void update(Long id, Long doctorId, MedicalRecordRequest req) {
        MedicalRecord mr = medicalRecordMapper.selectById(id);
        if (mr == null || !Objects.equals(mr.getDoctorId(), doctorId)) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        validateRecordContent(req);
        if (isEditWindowExpired(mr)) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED);
        }
        mr.setChiefComplaint(trimToNull(req.getChiefComplaint()));
        mr.setPresentIllness(trimToNull(req.getPresentIllness()));
        mr.setPastHistory(trimToNull(req.getPastHistory()));
        mr.setDiagnosis(trimToNull(req.getDiagnosis()));
        mr.setAdvice(trimToNull(req.getAdvice()));
        medicalRecordMapper.updateById(mr);
    }

    private void validateRecordContent(MedicalRecordRequest req) {
        if (req == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "病历内容不能为空");
        }
        boolean hasChiefComplaint = req.getChiefComplaint() != null && !req.getChiefComplaint().isBlank();
        boolean hasDiagnosis = req.getDiagnosis() != null && !req.getDiagnosis().isBlank();
        if (!hasChiefComplaint && !hasDiagnosis) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少填写主诉或临床诊断");
        }
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static boolean isEditWindowExpired(MedicalRecord mr) {
        if (mr == null || mr.getCreateTime() == null) {
            return false;
        }
        LocalDateTime deadline = mr.getCreateTime().plusHours(EDIT_WINDOW_HOURS);
        return LocalDateTime.now().isAfter(deadline);
    }

    public static void fillEditWindow(MedicalRecord mr) {
        if (mr == null) {
            return;
        }
        if (mr.getCreateTime() == null) {
            mr.setEditDeadline(null);
            mr.setEditable(true);
            mr.setRemainingEditSeconds(null);
            return;
        }
        LocalDateTime deadline = mr.getCreateTime().plusHours(EDIT_WINDOW_HOURS);
        long remaining = Duration.between(LocalDateTime.now(), deadline).getSeconds();
        mr.setEditDeadline(deadline);
        mr.setEditable(remaining > 0);
        mr.setRemainingEditSeconds(Math.max(0L, remaining));
    }
}
