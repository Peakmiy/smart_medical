package com.example.smart_medical_system.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.entity.Admin;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final AdminMapper adminMapper;
    private final DoctorMapper doctorMapper;
    private final PatientMapper patientMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        resetAdminPassword();
        resetDoctorPasswords();
        resetPatientPasswords();
    }

    private void resetAdminPassword() {
        Admin admin = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>().eq(Admin::getUsername, "admin"));
        if (admin != null) {
            admin.setPassword(passwordEncoder.encode("admin123"));
            adminMapper.updateById(admin);
            log.info("管理员密码已重置，默认密码: admin123");
        }
    }

    private void resetDoctorPasswords() {
        var doctors = doctorMapper.selectList(null);
        for (Doctor d : doctors) {
            d.setPassword(passwordEncoder.encode("doctor123"));
            doctorMapper.updateById(d);
        }
        log.info("所有医生密码已重置，默认密码: doctor123");
    }

    private void resetPatientPasswords() {
        var patients = patientMapper.selectList(null);
        for (Patient p : patients) {
            p.setPassword(passwordEncoder.encode("123456"));
            patientMapper.updateById(p);
        }
        log.info("所有患者密码已重置，默认密码: 123456");
    }
}
