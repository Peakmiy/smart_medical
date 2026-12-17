package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.DoctorProfileUpdateRequest;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DoctorServiceImplTest {

    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private ScheduleMapper scheduleMapper;
    @Mock
    private AppointmentMapper appointmentMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ScheduleCacheService scheduleCacheService;
    @Mock
    private AppointmentStockService appointmentStockService;

    @InjectMocks
    private DoctorServiceImpl doctorService;

    @Test
    void updateProfile_onlyMapsWhitelistedFieldsAndPreservesSensitiveFieldsNull() {
        Doctor existing = new Doctor();
        existing.setId(5L);
        existing.setDeptId(2L);
        existing.setTitle("主治医师");
        existing.setStatus(1);
        when(doctorMapper.selectById(5L)).thenReturn(existing);

        DoctorProfileUpdateRequest req = new DoctorProfileUpdateRequest();
        req.setName("  林浩  ");
        req.setGender(1);
        req.setSpecialty("  消化道疾病  ");
        req.setIntro("  从医15年  ");
        req.setAvatar("https://example.com/avatar.png");

        doctorService.updateProfile(5L, req);

        ArgumentCaptor<Doctor> captor = ArgumentCaptor.forClass(Doctor.class);
        verify(doctorMapper).updateById(captor.capture());
        Doctor updated = captor.getValue();

        assertEquals(5L, updated.getId());
        assertEquals("林浩", updated.getName());
        assertEquals(1, updated.getGender());
        assertEquals("消化道疾病", updated.getSpecialty());
        assertEquals("从医15年", updated.getIntro());
        assertEquals("https://example.com/avatar.png", updated.getAvatar());

        // 敏感字段必须保持 null，避免 updateById 覆盖数据库中的科室/职称/状态/账号密码
        assertNull(updated.getDeptId());
        assertNull(updated.getTitle());
        assertNull(updated.getStatus());
        assertNull(updated.getUsername());
        assertNull(updated.getPassword());
    }

    @Test
    void updateProfile_rejectsBlankName() {
        Doctor existing = new Doctor();
        existing.setId(5L);
        when(doctorMapper.selectById(5L)).thenReturn(existing);

        DoctorProfileUpdateRequest req = new DoctorProfileUpdateRequest();
        req.setName("   ");

        BusinessException ex = assertThrows(BusinessException.class, () -> doctorService.updateProfile(5L, req));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(doctorMapper, never()).updateById(any(Doctor.class));
    }

    @Test
    void updateProfile_throwsNotFoundWhenDoctorMissing() {
        when(doctorMapper.selectById(999L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> doctorService.updateProfile(999L, new DoctorProfileUpdateRequest()));
        assertEquals(ErrorCode.DOCTOR_NOT_FOUND.getCode(), ex.getCode());
        verify(doctorMapper, never()).updateById(any(Doctor.class));
    }

    @Test
    void updateProfile_supportsClearingAvatarAndRejectsUnsafeAvatarUrl() {
        Doctor existing = new Doctor();
        existing.setId(5L);
        when(doctorMapper.selectById(5L)).thenReturn(existing);

        DoctorProfileUpdateRequest clearReq = new DoctorProfileUpdateRequest();
        clearReq.setAvatar("");
        doctorService.updateProfile(5L, clearReq);
        verify(doctorMapper).update(isNull(), any());

        DoctorProfileUpdateRequest unsafeReq = new DoctorProfileUpdateRequest();
        unsafeReq.setAvatar("javascript:alert(1)");
        assertThrows(BusinessException.class, () -> doctorService.updateProfile(5L, unsafeReq));
    }
}
