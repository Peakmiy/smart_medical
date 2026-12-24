package com.example.smart_medical_system.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.entity.Admin;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.KnowledgeDocumentService;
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
    private final KnowledgeDocumentService knowledgeDocumentService;

    /** init.sql 中种子数据使用的占位哈希（仅在仍为占位值时初始化，避免重启覆盖真实密码） */
    private static final String PLACEHOLDER_HASH =
            "$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW";

    @Override
    public void run(String... args) {
        initAdminPasswordIfPlaceholder();
        initDoctorPasswordsIfPlaceholder();
        initPatientPasswordsIfPlaceholder();
        initKnowledgeSeedDocumentsIfEmpty();
    }

    private void initKnowledgeSeedDocumentsIfEmpty() {
        try {
            knowledgeDocumentService.importSeedDocumentsIfEmpty();
        } catch (Exception ex) {
            log.warn("自动导入医疗 RAG 种子知识文档跳过（若为老库请先执行 db/migration_rag_knowledge.sql）: {}",
                    ex.getMessage());
        }
    }

    private void initAdminPasswordIfPlaceholder() {
        Admin admin = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>().eq(Admin::getUsername, "admin"));
        if (admin != null && PLACEHOLDER_HASH.equals(admin.getPassword())) {
            admin.setPassword(passwordEncoder.encode("admin123"));
            adminMapper.updateById(admin);
            log.info("初始化默认管理员演示密码完成");
        }
    }

    private void initDoctorPasswordsIfPlaceholder() {
        var doctors = doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getPassword, PLACEHOLDER_HASH));
        if (doctors.isEmpty()) return;
        for (Doctor d : doctors) {
            d.setPassword(passwordEncoder.encode("doctor123"));
            doctorMapper.updateById(d);
        }
        log.info("初始化 {} 个默认医生演示密码完成", doctors.size());
    }

    private void initPatientPasswordsIfPlaceholder() {
        var patients = patientMapper.selectList(
                new LambdaQueryWrapper<Patient>().eq(Patient::getPassword, PLACEHOLDER_HASH));
        if (patients.isEmpty()) return;
        for (Patient p : patients) {
            p.setPassword(passwordEncoder.encode("123456"));
            patientMapper.updateById(p);
        }
        log.info("初始化 {} 个默认患者演示密码完成", patients.size());
    }
}
