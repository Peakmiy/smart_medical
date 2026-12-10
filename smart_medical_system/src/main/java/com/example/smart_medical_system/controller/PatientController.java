package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.*;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.service.PatientService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PatientController {
    private final PatientService patientService;

    @PostMapping("/api/patient/send-code")
    public Result<?> sendCode(@Valid @RequestBody SendCodeRequest req) {
        patientService.sendCode(req.getPhone());
        return Result.ok();
    }

    @PostMapping("/api/patient/register")
    public Result<?> register(@Valid @RequestBody RegisterRequest req) {
        return Result.ok(patientService.register(req));
    }

    @PostMapping("/api/patient/login")
    public Result<?> login(@Valid @RequestBody LoginRequest req) {
        return Result.ok(patientService.login(req));
    }

    @PostMapping("/api/patient/login-by-code")
    public Result<?> loginByCode(@Valid @RequestBody SendCodeRequest req) {
        return Result.ok(patientService.loginByCode(req));
    }

    @GetMapping("/api/patient/profile")
    public Result<?> getProfile(Authentication auth) {
        return Result.ok(patientService.getProfile((Long) auth.getPrincipal()));
    }

    @PutMapping("/api/patient/profile")
    public Result<?> updateProfile(Authentication auth, @RequestBody Patient update) {
        patientService.updateProfile((Long) auth.getPrincipal(), update);
        return Result.ok();
    }

    @PutMapping("/api/patient/password")
    public Result<?> changePassword(Authentication auth, @RequestBody PasswordChangeRequest req) {
        patientService.changePassword((Long) auth.getPrincipal(), req);
        return Result.ok();
    }
}
