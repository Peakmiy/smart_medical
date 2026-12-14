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

    void sendCode(String phone);

    LoginResponse register(RegisterRequest req);

    LoginResponse login(LoginRequest req);

    LoginResponse loginByCode(LoginByCodeRequest req);

    Patient getProfile(Long patientId);

    void updateProfile(Long patientId, PatientProfileUpdateRequest req);

    void changePassword(Long patientId, PasswordChangeRequest req);

    Page<Patient> page(int page, int size, String keyword);
}
