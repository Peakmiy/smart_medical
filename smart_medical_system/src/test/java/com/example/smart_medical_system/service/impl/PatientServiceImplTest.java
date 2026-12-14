package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.LoginByCodeRequest;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.PatientProfileUpdateRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.SmsCodeService;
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
class PatientServiceImplTest {

    @Mock
    private PatientMapper patientMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private SmsCodeService smsCodeService;

    @InjectMocks
    private PatientServiceImpl patientService;

    @Test
    void updateProfile_onlyMapsWhitelistedFieldsAndPreservesSensitiveFieldsNull() {
        Patient existing = new Patient();
        existing.setId(12L);
        existing.setPhone("13800138000");
        existing.setStatus(1);
        when(patientMapper.selectById(12L)).thenReturn(existing);

        PatientProfileUpdateRequest req = new PatientProfileUpdateRequest();
        req.setName("  张三  ");
        req.setGender(1);
        req.setAge(28);
        req.setAvatar("https://example.com/p.png");

        patientService.updateProfile(12L, req);

        ArgumentCaptor<Patient> captor = ArgumentCaptor.forClass(Patient.class);
        verify(patientMapper).updateById(captor.capture());
        Patient updated = captor.getValue();

        assertEquals(12L, updated.getId());
        assertEquals("张三", updated.getName());
        assertEquals(1, updated.getGender());
        assertEquals(28, updated.getAge());
        assertEquals("https://example.com/p.png", updated.getAvatar());

        // 敏感字段必须保持 null，避免 updateById 覆盖手机号/密码/账号状态
        assertNull(updated.getPhone());
        assertNull(updated.getPassword());
        assertNull(updated.getStatus());
        assertNull(updated.getCreateTime());
    }

    @Test
    void updateProfile_rejectsBlankName() {
        Patient existing = new Patient();
        existing.setId(12L);
        when(patientMapper.selectById(12L)).thenReturn(existing);

        PatientProfileUpdateRequest req = new PatientProfileUpdateRequest();
        req.setName("  ");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.updateProfile(12L, req));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(patientMapper, never()).updateById(any(Patient.class));
    }

    @Test
    void changePassword_rejectsBlankOrShortNewPassword() {
        PasswordChangeRequest req = new PasswordChangeRequest();
        req.setOldPassword("123456");
        req.setNewPassword("123");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.changePassword(12L, req));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(patientMapper, never()).selectById(any());
    }

    @Test
    void sendCode_delegatesNormalizedPhoneAndIpToSmsCodeService() {
        patientService.sendCode(" 13800138000 ", "127.0.0.1");

        verify(smsCodeService).sendCode("13800138000", "127.0.0.1");
    }

    @Test
    void sendCode_rejectsInvalidPhoneFormatBeforeCallingSmsCodeService() {
        for (String invalidPhone : new String[]{"", "   ", "12345", "12800138000", "15,12345678", "138001380001"}) {
            BusinessException ex = assertThrows(BusinessException.class, () -> patientService.sendCode(invalidPhone, "127.0.0.1"));
            assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        }
        verify(smsCodeService, never()).sendCode(any(), any());
    }

    @Test
    void sendCode_acceptsModernCarrierPrefix() {
        patientService.sendCode("19512345678", "127.0.0.1");

        verify(smsCodeService).sendCode("19512345678", "127.0.0.1");
    }

    @Test
    void register_rejectsInvalidPhoneFormat() {
        RegisterRequest req = new RegisterRequest();
        req.setPhone("15,12345678");
        req.setCode("123456");
        req.setPassword("secret123");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.register(req, "127.0.0.1"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(smsCodeService, never()).verifyCode(any(), any(), any());
        verify(patientMapper, never()).insert(any(Patient.class));
    }

    @Test
    void register_rejectsWhenVerifyCodeFails() {
        RegisterRequest req = new RegisterRequest();
        req.setPhone("13800138000");
        req.setCode("111111");
        req.setPassword("secret123");
        doThrow(new BusinessException(ErrorCode.INVALID_VERIFY_CODE))
                .when(smsCodeService).verifyCode("13800138000", "111111", "127.0.0.1");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.register(req, "127.0.0.1"));
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getCode(), ex.getCode());
        verify(patientMapper, never()).insert(any(Patient.class));
    }

    @Test
    void loginByCode_rejectsWhenVerifyCodeFails() {
        LoginByCodeRequest req = new LoginByCodeRequest();
        req.setPhone("13800138000");
        req.setCode("123456");
        doThrow(new BusinessException(ErrorCode.INVALID_VERIFY_CODE))
                .when(smsCodeService).verifyCode("13800138000", "123456", "127.0.0.1");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.loginByCode(req, "127.0.0.1"));
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getCode(), ex.getCode());
        verify(patientMapper, never()).selectOne(any());
    }
}
