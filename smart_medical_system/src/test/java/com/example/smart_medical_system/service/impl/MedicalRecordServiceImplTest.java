package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.MedicalRecordRequest;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MedicalRecordServiceImplTest {

    @Mock
    private MedicalRecordMapper medicalRecordMapper;
    @Mock
    private AppointmentMapper appointmentMapper;

    @InjectMocks
    private MedicalRecordServiceImpl medicalRecordService;

    @BeforeAll
    static void initMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, MedicalRecord.class);
        TableInfoHelper.initTableInfo(assistant, Appointment.class);
    }

    @Test
    void getByAppointmentId_fillsEditWindowMetadata() {
        Appointment appt = new Appointment();
        appt.setId(100L);
        appt.setDoctorId(7L);
        appt.setPatientId(3L);

        MedicalRecord mr = new MedicalRecord();
        mr.setId(10L);
        mr.setAppointmentId(100L);
        mr.setCreateTime(LocalDateTime.now().minusHours(2));

        when(appointmentMapper.selectById(100L)).thenReturn(appt);
        when(medicalRecordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(mr));

        MedicalRecord res = medicalRecordService.getByAppointmentId(100L, 7L, AuthContext.ROLE_DOCTOR);

        assertNotNull(res.getEditDeadline());
        assertTrue(res.getEditable());
        assertTrue(res.getRemainingEditSeconds() > 0);
    }

    @Test
    void create_rejectsWhenBothChiefComplaintAndDiagnosisBlank() {
        Appointment appt = new Appointment();
        appt.setId(100L);
        appt.setDoctorId(7L);
        appt.setStatus("IN_PROGRESS");

        MedicalRecordRequest req = new MedicalRecordRequest();
        req.setAppointmentId(100L);
        req.setChiefComplaint("   ");
        req.setDiagnosis("");

        when(appointmentMapper.selectById(100L)).thenReturn(appt);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> medicalRecordService.create(7L, req));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }

    @Test
    void update_rejectsWhenPast24Hours() {
        MedicalRecord expired = new MedicalRecord();
        expired.setId(10L);
        expired.setDoctorId(7L);
        expired.setCreateTime(LocalDateTime.now().minusHours(25));

        MedicalRecordRequest req = new MedicalRecordRequest();
        req.setDiagnosis("更新诊断");

        when(medicalRecordMapper.selectById(10L)).thenReturn(expired);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> medicalRecordService.update(10L, 7L, req));
        assertEquals(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED.getCode(), ex.getCode());
        assertFalse(MedicalRecordServiceImpl.isEditWindowExpired(null));
    }
}
