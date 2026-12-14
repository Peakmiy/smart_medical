package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.LoginByCodeRequest;
import com.example.smart_medical_system.dto.LoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.PatientProfileUpdateRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.entity.Patient;

public interface PatientService {

    default void sendCode(String phone) {
        sendCode(phone, null);
    }

    void sendCode(String phone, String clientIp);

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

    Page<Patient> page(int page, int size, String keyword);
}
