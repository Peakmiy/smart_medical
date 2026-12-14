package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.common.ValidationConstants;
import com.example.smart_medical_system.enums.SmsCodeScene;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PhoneValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        validatorFactory.close();
    }

    @Test
    void registerRequest_acceptsValidPhonesIncludingModernCarriers() {
        for (String phone : new String[]{"13800138000", "16512345678", "17212345678", "19512345678", "19912345678"}) {
            RegisterRequest req = new RegisterRequest();
            req.setPhone(phone);
            req.setCode("123456");
            req.setPassword("secret123");

            Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(req);
            assertTrue(violations.isEmpty(), "Expected valid phone: " + phone);
        }
    }

    @Test
    void registerRequest_rejectsInvalidPhonesIncludingCommaBug() {
        for (String phone : new String[]{"15,12345678", "12800138000", "1380013800", "138001380001", "abcdefghijk"}) {
            RegisterRequest req = new RegisterRequest();
            req.setPhone(phone);
            req.setCode("123456");
            req.setPassword("secret123");

            Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(req);
            assertFalse(violations.isEmpty(), "Expected invalid phone: " + phone);
            assertTrue(violations.stream().anyMatch(v -> ValidationConstants.PHONE_INVALID_MSG.equals(v.getMessage())));
        }
    }

    @Test
    void sendCodeRequest_validatesPhoneFormatAndDefaultsSceneToRegister() {
        SendCodeRequest validReq = new SendCodeRequest();
        validReq.setPhone("19512345678");
        assertEquals(SmsCodeScene.REGISTER, validReq.getScene());
        assertTrue(validator.validate(validReq).isEmpty());

        validReq.setScene(SmsCodeScene.LOGIN);
        assertTrue(validator.validate(validReq).isEmpty());

        SendCodeRequest invalidReq = new SendCodeRequest();
        invalidReq.setPhone("15,12345678");
        Set<ConstraintViolation<SendCodeRequest>> violations = validator.validate(invalidReq);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> ValidationConstants.PHONE_INVALID_MSG.equals(v.getMessage())));
    }

    @Test
    void loginByCodeRequest_validatesPhoneAndSixDigitCode() {
        LoginByCodeRequest validReq = new LoginByCodeRequest();
        validReq.setPhone("13800138000");
        validReq.setCode("654321");
        assertTrue(validator.validate(validReq).isEmpty());

        LoginByCodeRequest badPhone = new LoginByCodeRequest();
        badPhone.setPhone("12345");
        badPhone.setCode("654321");
        assertTrue(validator.validate(badPhone).stream()
                .anyMatch(v -> ValidationConstants.PHONE_INVALID_MSG.equals(v.getMessage())));

        LoginByCodeRequest badCode = new LoginByCodeRequest();
        badCode.setPhone("13800138000");
        badCode.setCode("12ab56");
        assertTrue(validator.validate(badCode).stream()
                .anyMatch(v -> ValidationConstants.VERIFY_CODE_INVALID_MSG.equals(v.getMessage())));
    }

    @Test
    void resetPasswordRequest_validatesPhoneCodeAndNewPassword() {
        ResetPasswordRequest validReq = new ResetPasswordRequest();
        validReq.setPhone("13800138000");
        validReq.setCode("123456");
        validReq.setNewPassword("newPass123");
        assertTrue(validator.validate(validReq).isEmpty());

        ResetPasswordRequest shortPwd = new ResetPasswordRequest();
        shortPwd.setPhone("13800138000");
        shortPwd.setCode("123456");
        shortPwd.setNewPassword("12345");
        assertTrue(validator.validate(shortPwd).stream()
                .anyMatch(v -> "新密码长度不能少于 6 位".equals(v.getMessage())));

        ResetPasswordRequest badPhone = new ResetPasswordRequest();
        badPhone.setPhone("15,12345678");
        badPhone.setCode("123456");
        badPhone.setNewPassword("newPass123");
        assertTrue(validator.validate(badPhone).stream()
                .anyMatch(v -> ValidationConstants.PHONE_INVALID_MSG.equals(v.getMessage())));
    }
}
