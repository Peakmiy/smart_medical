package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.AvatarUrlValidator;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.common.IdCardValidator;
import com.example.smart_medical_system.common.ValidationConstants;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.LoginByCodeRequest;
import com.example.smart_medical_system.dto.LoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.PatientProfileUpdateRequest;
import com.example.smart_medical_system.dto.RegisterRequest;
import com.example.smart_medical_system.dto.ResetPasswordRequest;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.enums.GenderEnum;
import com.example.smart_medical_system.enums.SmsCodeScene;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.PatientService;
import com.example.smart_medical_system.service.SmsCodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class PatientServiceImpl implements PatientService {
    private final PatientMapper patientMapper;
    private final PasswordEncoder passwordEncoder;
    private final SmsCodeService smsCodeService;

    @Override
    public void sendCode(String phone, SmsCodeScene scene, String clientIp) {
        String normalizedPhone = validatePhone(phone);
        SmsCodeScene effectiveScene = scene == null ? SmsCodeScene.REGISTER : scene;
        smsCodeService.sendCode(
                normalizedPhone,
                effectiveScene,
                clientIp,
                () -> validateAccountForSmsScene(normalizedPhone, effectiveScene)
        );
    }

    @Override
    public LoginResponse register(RegisterRequest req, String clientIp) {
        String phone = validatePhone(req == null ? null : req.getPhone());
        smsCodeService.verifyCode(phone, req.getCode(), SmsCodeScene.REGISTER, clientIp);
        Patient exist = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, phone));
        if (exist != null) throw new BusinessException(ErrorCode.PATIENT_PHONE_EXISTS);
        Patient p = new Patient();
        p.setPhone(phone);
        p.setPassword(passwordEncoder.encode(req.getPassword()));
        p.setGender(GenderEnum.UNKNOWN.getCode());
        p.setStatus(1);
        patientMapper.insert(p);
        String token = AuthContext.login(AuthContext.ROLE_PATIENT, p.getId());
        return new LoginResponse(token, "", p.getId(), resolveDisplayName(p), AuthContext.ROLE_PATIENT, p.getAvatar());
    }

    private void validateAccountForSmsScene(String phone, SmsCodeScene scene) {
        Patient exist = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, phone));
        if (scene == SmsCodeScene.REGISTER) {
            if (exist != null) {
                throw new BusinessException(ErrorCode.PATIENT_PHONE_EXISTS);
            }
            return;
        }
        // LOGIN 与 RESET_PASSWORD 均要求账号已注册且未被禁用
        if (exist == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "该手机号未注册，请先注册");
        }
        if (Integer.valueOf(0).equals(exist.getStatus())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
    }

    private String validatePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, ValidationConstants.PHONE_REQUIRED_MSG);
        }
        String trimmed = phone.trim();
        if (!trimmed.matches(ValidationConstants.PHONE_REGEX)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, ValidationConstants.PHONE_INVALID_MSG);
        }
        return trimmed;
    }

    @Override
    public LoginResponse login(LoginRequest req) {
        Patient p = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, req.getPhone()));
        if (p == null || !passwordEncoder.matches(req.getPassword(), p.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        if (p.getStatus() == 0) throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        String token = AuthContext.login(AuthContext.ROLE_PATIENT, p.getId());
        return new LoginResponse(token, "", p.getId(), resolveDisplayName(p), AuthContext.ROLE_PATIENT, p.getAvatar());
    }

    @Override
    public LoginResponse loginByCode(LoginByCodeRequest req, String clientIp) {
        String phone = validatePhone(req == null ? null : req.getPhone());
        smsCodeService.verifyCode(phone, req.getCode(), SmsCodeScene.LOGIN, clientIp);
        Patient p = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, phone));
        if (p == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "该手机号未注册，请先注册");
        }
        if (Integer.valueOf(0).equals(p.getStatus())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        String token = AuthContext.login(AuthContext.ROLE_PATIENT, p.getId());
        return new LoginResponse(token, "", p.getId(), resolveDisplayName(p), AuthContext.ROLE_PATIENT, p.getAvatar());
    }

    private String resolveDisplayName(Patient p) {
        if (p.getName() != null && !p.getName().isBlank()) {
            return p.getName().trim();
        }
        return formatDefaultName(p.getPhone());
    }

    private String formatDefaultName(String phone) {
        if (phone == null || phone.isBlank()) {
            return "患者用户";
        }
        String trimmed = phone.trim();
        if (trimmed.length() >= 7) {
            return "用户" + trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
        }
        return "用户" + trimmed;
    }

    @Override
    public Patient getProfile(Long patientId) {
        return patientMapper.selectById(patientId);
    }

    @Override
    @Transactional
    public void updateProfile(Long patientId, PatientProfileUpdateRequest req) {
        if (req == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "修改内容不能为空");
        }
        Patient existing = patientMapper.selectById(patientId);
        if (existing == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND);
        }

        // 仅白名单字段允许患者自行修改，严禁通过请求体篡改 phone / password / status / createTime
        Patient entity = new Patient();
        entity.setId(patientId);
        boolean hasNonNullUpdate = false;
        boolean clearIdCard = false;
        boolean clearAvatar = false;

        if (req.getName() != null) {
            String trimmedName = req.getName().trim();
            if (trimmedName.isEmpty()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "真实姓名不能为空");
            }
            entity.setName(trimmedName);
            hasNonNullUpdate = true;
        }
        if (req.getGender() != null) {
            if (!GenderEnum.isValid(req.getGender())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "性别参数无效");
            }
            entity.setGender(req.getGender());
            hasNonNullUpdate = true;
        }
        if (req.getAge() != null) {
            entity.setAge(req.getAge());
            hasNonNullUpdate = true;
        }
        if (req.getIdCard() != null) {
            String normalizedIdCard = IdCardValidator.normalizeAndValidate(req.getIdCard());
            if (normalizedIdCard.isEmpty()) {
                clearIdCard = true;
            } else {
                entity.setIdCard(normalizedIdCard);
                hasNonNullUpdate = true;
            }
        }
        if (req.getAvatar() != null) {
            String normalizedAvatar = AvatarUrlValidator.normalizeAndValidate(req.getAvatar());
            if (normalizedAvatar.isEmpty()) {
                clearAvatar = true;
            } else {
                entity.setAvatar(normalizedAvatar);
                hasNonNullUpdate = true;
            }
        }

        if (hasNonNullUpdate || (!clearIdCard && !clearAvatar)) {
            patientMapper.updateById(entity);
        }
        if (clearIdCard || clearAvatar) {
            UpdateWrapper<Patient> uw = new UpdateWrapper<Patient>()
                    .eq("id", patientId)
                    .set("update_time", LocalDateTime.now());
            if (clearIdCard) {
                uw.set("id_card", null);
            }
            if (clearAvatar) {
                uw.set("avatar", null);
            }
            patientMapper.update(null, uw);
        }
    }

    @Override
    public void changePassword(Long patientId, PasswordChangeRequest req) {
        if (req == null || req.getOldPassword() == null || req.getOldPassword().isBlank()
                || req.getNewPassword() == null || req.getNewPassword().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请完整填写原密码和新密码");
        }
        String newPassword = req.getNewPassword().trim();
        if (newPassword.length() < 6) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码长度不能少于 6 位");
        }
        Patient p = patientMapper.selectById(patientId);
        if (p == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND);
        }
        if (!passwordEncoder.matches(req.getOldPassword(), p.getPassword()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码错误");
        if (passwordEncoder.matches(newPassword, p.getPassword())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能与原密码相同");
        }
        p.setPassword(passwordEncoder.encode(newPassword));
        patientMapper.updateById(p);
        AuthContext.logoutAccount(AuthContext.ROLE_PATIENT, patientId);
    }

    @Override
    public void resetPassword(ResetPasswordRequest req, String clientIp) {
        String phone = validatePhone(req == null ? null : req.getPhone());
        if (req.getNewPassword() == null || req.getNewPassword().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请输入新密码");
        }
        String newPassword = req.getNewPassword().trim();
        if (newPassword.length() < 6) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码长度不能少于 6 位");
        }

        smsCodeService.verifyCode(phone, req.getCode(), SmsCodeScene.RESET_PASSWORD, clientIp);

        Patient p = patientMapper.selectOne(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPhone, phone));
        if (p == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "该手机号未注册，请先注册");
        }
        if (Integer.valueOf(0).equals(p.getStatus())) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }

        Patient update = new Patient();
        update.setId(p.getId());
        update.setPassword(passwordEncoder.encode(newPassword));
        patientMapper.updateById(update);
        AuthContext.logoutAccount(AuthContext.ROLE_PATIENT, p.getId());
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
