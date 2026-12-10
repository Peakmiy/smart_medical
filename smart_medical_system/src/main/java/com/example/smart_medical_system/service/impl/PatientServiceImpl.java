package com.example.smart_medical_system.service.impl;

import ch.qos.logback.core.testUtil.RandomUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.JwtUtils;
import com.example.smart_medical_system.dto.LoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.dto.SendCodeRequest;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.PatientService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;


import java.time.Duration;
import java.util.Random;

import static com.example.smart_medical_system.config.RedisContents.LOGIN_CODE_COOL_DOWN_KEY;
import static com.example.smart_medical_system.config.RedisContents.LOGIN_CODE_KEY;

@Service
@RequiredArgsConstructor
public class PatientServiceImpl implements PatientService {
    private final PatientMapper patientMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final RedisTemplate<String, Object> redisTemplate;

    @Override
    public void sendCode(String phone) {
        String key = LOGIN_CODE_KEY + phone;
        if (Boolean.TRUE.equals(redisTemplate.hasKey(key)))
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS, "验证码发送过于频繁，请稍后再试");
        String code = String.format("%06d", new Random().nextInt(999999));
        redisTemplate.opsForValue().set(key, code, Duration.ofMinutes(5));
        redisTemplate.opsForValue().set(LOGIN_CODE_COOL_DOWN_KEY + phone, "1", Duration.ofSeconds(60));
        System.out.println("=== Verification code for " + phone + ": " + code + " ===");
    }

    @Override
    public LoginResponse register(RegisterRequest req) {
        String key = LOGIN_CODE_KEY + req.getPhone();
        String storedCode = (String) redisTemplate.opsForValue().get(key);
        if (storedCode == null || !storedCode.equals(req.getCode()))
            throw new BusinessException(ErrorCode.INVALID_VERIFY_CODE);
        Patient exist = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, req.getPhone()));
        if (exist != null) throw new BusinessException(ErrorCode.PATIENT_PHONE_EXISTS);
        Patient p = new Patient();
        p.setPhone(req.getPhone());
        p.setPassword(passwordEncoder.encode(req.getPassword()));
        p.setStatus(1);
        patientMapper.insert(p);
        redisTemplate.delete(key);
        String token = jwtUtils.generateToken(p.getId(), "PATIENT");
        String refresh = jwtUtils.generateRefreshToken(p.getId(), "PATIENT");
        return new LoginResponse(token, refresh, p.getId(), p.getPhone(), "PATIENT");
    }

    @Override
    public LoginResponse login(LoginRequest req) {
        Patient p = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, req.getPhone()));
        if (p == null || !passwordEncoder.matches(req.getPassword(), p.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        if (p.getStatus() == 0) throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        String token = jwtUtils.generateToken(p.getId(), "PATIENT");
        String refresh = jwtUtils.generateRefreshToken(p.getId(), "PATIENT");
        return new LoginResponse(token, refresh, p.getId(), p.getName() != null ? p.getName() : p.getPhone(), "PATIENT");
    }

    @Override
    public LoginResponse loginByCode(SendCodeRequest req) {
        String key = LOGIN_CODE_KEY + req.getPhone();
        String storedCode = (String) redisTemplate.opsForValue().get(key);
        if (storedCode == null) throw new BusinessException(ErrorCode.BAD_REQUEST, "请先获取验证码");
        Patient p = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, req.getPhone()));
        if (p == null) throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND);
        if (p.getStatus() == 0) throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        redisTemplate.delete(key);
        String token = jwtUtils.generateToken(p.getId(), "PATIENT");
        String refresh = jwtUtils.generateRefreshToken(p.getId(), "PATIENT");
        return new LoginResponse(token, refresh, p.getId(), p.getName() != null ? p.getName() : p.getPhone(), "PATIENT");
    }

    @Override
    public Patient getProfile(Long patientId) {
        return patientMapper.selectById(patientId);
    }

    @Override
    public void updateProfile(Long patientId, Patient update) {
        update.setId(patientId);
        update.setPhone(null);
        update.setPassword(null);
        patientMapper.updateById(update);
    }

    @Override
    public void changePassword(Long patientId, PasswordChangeRequest req) {
        Patient p = patientMapper.selectById(patientId);
        if (!passwordEncoder.matches(req.getOldPassword(), p.getPassword()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码错误");
        p.setPassword(passwordEncoder.encode(req.getNewPassword()));
        patientMapper.updateById(p);
    }

    @Override
    public Page<Patient> page(int page, int size, String keyword) {
        LambdaQueryWrapper<Patient> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank())
            qw.and(w -> w.like(Patient::getPhone, keyword).or().like(Patient::getName, keyword));
        qw.orderByDesc(Patient::getCreateTime);
        return patientMapper.selectPage(new Page<>(page, size), qw);
    }
}
