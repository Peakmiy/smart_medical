package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.common.ValidationConstants;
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
    void sendCodeRequest_validatesPhoneFormat() {
        SendCodeRequest validReq = new SendCodeRequest();
        validReq.setPhone("19512345678");
        assertTrue(validator.validate(validReq).isEmpty());

        SendCodeRequest invalidReq = new SendCodeRequest();
        invalidReq.setPhone("15,12345678");
        Set<ConstraintViolation<SendCodeRequest>> violations = validator.validate(invalidReq);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> ValidationConstants.PHONE_INVALID_MSG.equals(v.getMessage())));
    }
}
