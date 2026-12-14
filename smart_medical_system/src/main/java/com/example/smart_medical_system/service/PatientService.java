package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.LoginByCodeRequest;
import com.example.smart_medical_system.dto.LoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.PatientProfileUpdateRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.dto.ResetPasswordRequest;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.enums.SmsCodeScene;

public interface PatientService {

    default void sendCode(String phone) {
        sendCode(phone, SmsCodeScene.REGISTER, null);
    }

    default void sendCode(String phone, String clientIp) {
        sendCode(phone, SmsCodeScene.REGISTER, clientIp);
    }

    void sendCode(String phone, SmsCodeScene scene, String clientIp);

    default LoginResponse register(RegisterRequest req) {
        return register(req, null);
    }

    LoginResponse register(RegisterRequest req, String clientIp);

    LoginResponse login(LoginRequest req);

    default LoginResponse loginByCode(LoginByCodeRequest req) {
        return loginByCode(req, null);
    }

    LoginResponse loginByCode(LoginByCodeRequest req, String clientIp);

    Patient getProfile(Long patientId);

    void updateProfile(Long patientId, PatientProfileUpdateRequest req);

    void changePassword(Long patientId, PasswordChangeRequest req);

    default void resetPassword(ResetPasswordRequest req) {
        resetPassword(req, null);
    }

    void resetPassword(ResetPasswordRequest req, String clientIp);

    Page<Patient> page(int page, int size, String keyword);
}
