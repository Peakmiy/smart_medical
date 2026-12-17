package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.LoginByCodeRequest;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.PatientProfileUpdateRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.dto.ResetPasswordRequest;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.enums.SmsCodeScene;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.SmsCodeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
    void updateProfile_validatesAndUppercasesIdCardAndSupportsClearingFields() {
        Patient existing = new Patient();
        existing.setId(12L);
        when(patientMapper.selectById(12L)).thenReturn(existing);

        PatientProfileUpdateRequest req = new PatientProfileUpdateRequest();
        req.setIdCard("11010519491231002x");
        req.setAvatar("");

        patientService.updateProfile(12L, req);

        ArgumentCaptor<Patient> captor = ArgumentCaptor.forClass(Patient.class);
        verify(patientMapper).updateById(captor.capture());
        assertEquals("11010519491231002X", captor.getValue().getIdCard());
        assertNull(captor.getValue().getAvatar());
        verify(patientMapper).update(isNull(), any());
    }

    @Test
    void updateProfile_rejectsInvalidIdCardAndUnsafeAvatarUrl() {
        Patient existing = new Patient();
        existing.setId(12L);
        when(patientMapper.selectById(12L)).thenReturn(existing);

        PatientProfileUpdateRequest badIdReq = new PatientProfileUpdateRequest();
        badIdReq.setIdCard("110105194912310021");
        assertThrows(BusinessException.class, () -> patientService.updateProfile(12L, badIdReq));

        PatientProfileUpdateRequest badAvatarReq = new PatientProfileUpdateRequest();
        badAvatarReq.setAvatar("javascript:alert(1)");
        assertThrows(BusinessException.class, () -> patientService.updateProfile(12L, badAvatarReq));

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
    void sendCode_registerPreCheckRejectsExistingPhone() {
        Patient existing = new Patient();
        existing.setId(1L);
        existing.setPhone("13800138000");
        when(patientMapper.selectOne(any())).thenReturn(existing);
        doAnswer(inv -> {
            inv.<Runnable>getArgument(3).run();
            return null;
        }).when(smsCodeService).sendCode(eq("13800138000"), eq(SmsCodeScene.REGISTER), eq("127.0.0.1"), any());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> patientService.sendCode(" 13800138000 ", SmsCodeScene.REGISTER, "127.0.0.1"));
        assertEquals(ErrorCode.PATIENT_PHONE_EXISTS.getCode(), ex.getCode());
    }

    @Test
    void sendCode_loginPreCheckRejectsUnregisteredPhone() {
        when(patientMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            inv.<Runnable>getArgument(3).run();
            return null;
        }).when(smsCodeService).sendCode(eq("13800138000"), eq(SmsCodeScene.LOGIN), eq("127.0.0.1"), any());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> patientService.sendCode("13800138000", SmsCodeScene.LOGIN, "127.0.0.1"));
        assertEquals(ErrorCode.PATIENT_NOT_FOUND.getCode(), ex.getCode());
        assertEquals("该手机号未注册，请先注册", ex.getMessage());
    }

    @Test
    void sendCode_loginPreCheckRejectsDisabledAccount() {
        Patient disabled = new Patient();
        disabled.setId(2L);
        disabled.setPhone("13800138000");
        disabled.setStatus(0);
        when(patientMapper.selectOne(any())).thenReturn(disabled);
        doAnswer(inv -> {
            inv.<Runnable>getArgument(3).run();
            return null;
        }).when(smsCodeService).sendCode(eq("13800138000"), eq(SmsCodeScene.LOGIN), eq("127.0.0.1"), any());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> patientService.sendCode("13800138000", SmsCodeScene.LOGIN, "127.0.0.1"));
        assertEquals(ErrorCode.ACCOUNT_DISABLED.getCode(), ex.getCode());
    }

    @Test
    void sendCode_loginPreCheckAllowsActiveAccount() {
        Patient active = new Patient();
        active.setId(3L);
        active.setPhone("19512345678");
        active.setStatus(1);
        when(patientMapper.selectOne(any())).thenReturn(active);
        doAnswer(inv -> {
            inv.<Runnable>getArgument(3).run();
            return null;
        }).when(smsCodeService).sendCode(eq("19512345678"), eq(SmsCodeScene.LOGIN), eq("127.0.0.1"), any());

        assertDoesNotThrow(() -> patientService.sendCode("19512345678", SmsCodeScene.LOGIN, "127.0.0.1"));
        verify(smsCodeService).sendCode(eq("19512345678"), eq(SmsCodeScene.LOGIN), eq("127.0.0.1"), any());
    }

    @Test
    void sendCode_rejectsInvalidPhoneFormatBeforeCallingSmsCodeService() {
        for (String invalidPhone : new String[]{"", "   ", "12345", "12800138000", "15,12345678", "138001380001"}) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> patientService.sendCode(invalidPhone, SmsCodeScene.LOGIN, "127.0.0.1"));
            assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        }
        verify(smsCodeService, never()).sendCode(any(), any(), any(), any());
    }

    @Test
    void register_rejectsInvalidPhoneFormat() {
        RegisterRequest req = new RegisterRequest();
        req.setPhone("15,12345678");
        req.setCode("123456");
        req.setPassword("secret123");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.register(req, "127.0.0.1"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(smsCodeService, never()).verifyCode(any(), any(), any(), any());
        verify(patientMapper, never()).insert(any(Patient.class));
    }

    @Test
    void register_rejectsWhenVerifyCodeFails() {
        RegisterRequest req = new RegisterRequest();
        req.setPhone("13800138000");
        req.setCode("111111");
        req.setPassword("secret123");
        doThrow(new BusinessException(ErrorCode.INVALID_VERIFY_CODE))
                .when(smsCodeService).verifyCode("13800138000", "111111", SmsCodeScene.REGISTER, "127.0.0.1");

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
                .when(smsCodeService).verifyCode("13800138000", "123456", SmsCodeScene.LOGIN, "127.0.0.1");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.loginByCode(req, "127.0.0.1"));
        assertEquals(ErrorCode.INVALID_VERIFY_CODE.getCode(), ex.getCode());
        verify(patientMapper, never()).selectOne(any());
    }

    @Test
    void loginByCode_rejectsUnregisteredPhoneWithFriendlyMessage() {
        LoginByCodeRequest req = new LoginByCodeRequest();
        req.setPhone("13800138000");
        req.setCode("123456");
        when(patientMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.loginByCode(req, "127.0.0.1"));
        assertEquals(ErrorCode.PATIENT_NOT_FOUND.getCode(), ex.getCode());
        assertEquals("该手机号未注册，请先注册", ex.getMessage());
        verify(smsCodeService).verifyCode("13800138000", "123456", SmsCodeScene.LOGIN, "127.0.0.1");
    }

    @Test
    void sendCode_resetPasswordPreCheckRejectsUnregisteredPhone() {
        when(patientMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            inv.<Runnable>getArgument(3).run();
            return null;
        }).when(smsCodeService).sendCode(eq("13800138000"), eq(SmsCodeScene.RESET_PASSWORD), eq("127.0.0.1"), any());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> patientService.sendCode("13800138000", SmsCodeScene.RESET_PASSWORD, "127.0.0.1"));
        assertEquals(ErrorCode.PATIENT_NOT_FOUND.getCode(), ex.getCode());
        assertEquals("该手机号未注册，请先注册", ex.getMessage());
    }

    @Test
    void resetPassword_rejectsShortPasswordBeforeVerifyingCode() {
        ResetPasswordRequest req = new ResetPasswordRequest();
        req.setPhone("13800138000");
        req.setCode("123456");
        req.setNewPassword("12345");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.resetPassword(req, "127.0.0.1"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(smsCodeService, never()).verifyCode(any(), any(), any(), any());
        verify(patientMapper, never()).updateById(any(Patient.class));
    }

    @Test
    void resetPassword_rejectsDisabledAccount() {
        Patient disabled = new Patient();
        disabled.setId(15L);
        disabled.setPhone("13800138000");
        disabled.setStatus(0);
        when(patientMapper.selectOne(any())).thenReturn(disabled);

        ResetPasswordRequest req = new ResetPasswordRequest();
        req.setPhone("13800138000");
        req.setCode("123456");
        req.setNewPassword("newPass123");

        BusinessException ex = assertThrows(BusinessException.class, () -> patientService.resetPassword(req, "127.0.0.1"));
        assertEquals(ErrorCode.ACCOUNT_DISABLED.getCode(), ex.getCode());
        verify(smsCodeService).verifyCode("13800138000", "123456", SmsCodeScene.RESET_PASSWORD, "127.0.0.1");
        verify(patientMapper, never()).updateById(any(Patient.class));
    }

    @Test
    void resetPassword_updatesEncodedPasswordAndLogsOutAccountWithoutCheckingOldPassword() {
        Patient active = new Patient();
        active.setId(15L);
        active.setPhone("13800138000");
        active.setPassword("oldHash");
        active.setStatus(1);
        when(patientMapper.selectOne(any())).thenReturn(active);
        when(passwordEncoder.encode("newPass123")).thenReturn("newHash");

        ResetPasswordRequest req = new ResetPasswordRequest();
        req.setPhone(" 13800138000 ");
        req.setCode("654321");
        req.setNewPassword(" newPass123 ");

        try (MockedStatic<AuthContext> authMock = mockStatic(AuthContext.class)) {
            patientService.resetPassword(req, "127.0.0.1");

            verify(smsCodeService).verifyCode("13800138000", "654321", SmsCodeScene.RESET_PASSWORD, "127.0.0.1");
            verify(passwordEncoder, never()).matches(any(), any());
            ArgumentCaptor<Patient> captor = ArgumentCaptor.forClass(Patient.class);
            verify(patientMapper).updateById(captor.capture());
            assertEquals(15L, captor.getValue().getId());
            assertEquals("newHash", captor.getValue().getPassword());
            assertNull(captor.getValue().getPhone());
            authMock.verify(() -> AuthContext.logoutAccount(AuthContext.ROLE_PATIENT, 15L));
        }
    }
}
