package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.JwtUtils;
import com.example.smart_medical_system.dto.AdminLoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.entity.Admin;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.example.smart_medical_system.config.RedisContents.DEPARTMENT_ALL_KEY;

@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {
    private final AdminMapper adminMapper;
    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;
    private final PatientMapper patientMapper;
    private final MedicineMapper medicineMapper;
    private final AppointmentMapper appointmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final RedisTemplate<String, Object> redisTemplate;

    private void evictDepartmentCache() {
        redisTemplate.delete(DEPARTMENT_ALL_KEY);
    }

    @Override
    public LoginResponse login(AdminLoginRequest req) {
        Admin a = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>().eq(Admin::getUsername, req.getUsername()));
        if (a == null || !passwordEncoder.matches(req.getPassword(), a.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        String token = jwtUtils.generateToken(a.getId(), "ADMIN");
        String refresh = jwtUtils.generateRefreshToken(a.getId(), "ADMIN");
        return new LoginResponse(token, refresh, a.getId(), a.getUsername(), "ADMIN");
    }

    @Override
    public Page<Department> listDepartments(int page, int size, String keyword) {
        LambdaQueryWrapper<Department> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.like(Department::getName, keyword);
        qw.orderByAsc(Department::getSortOrder);
        return departmentMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    @Transactional
    public Department addDepartment(Department dept) {
        departmentMapper.insert(dept);
        evictDepartmentCache();
        return dept;
    }

    @Override
    @Transactional
    public void updateDepartment(Department dept) {
        departmentMapper.updateById(dept);
        evictDepartmentCache();
    }

    @Override
    @Transactional
    public void deleteDepartment(Long id) {
        Long count = doctorMapper.selectCount(
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getDeptId, id));
        if (count > 0) throw new BusinessException(ErrorCode.BAD_REQUEST, "科室下存在医生，无法删除");
        departmentMapper.deleteById(id);
        evictDepartmentCache();
    }

    @Override
    public Doctor addDoctor(Doctor doctor) {
        doctor.setPassword(passwordEncoder.encode(doctor.getPassword()));
        doctor.setStatus(1);
        doctorMapper.insert(doctor);
        return doctor;
    }

    @Override
    public void updateDoctor(Long id, Doctor doctor) {
        doctor.setId(id);
        doctor.setPassword(null);
        doctorMapper.updateById(doctor);
    }

    @Override
    public void toggleDoctorStatus(Long id) {
        Doctor d = doctorMapper.selectById(id);
        d.setStatus(d.getStatus() == 1 ? 0 : 1);
        doctorMapper.updateById(d);
    }

    @Override
    public void togglePatientStatus(Long id) {
        Patient p = patientMapper.selectById(id);
        p.setStatus(p.getStatus() == 1 ? 0 : 1);
        patientMapper.updateById(p);
    }

    @Override
    public Medicine addMedicine(Medicine m) { medicineMapper.insert(m); return m; }

    @Override
    public void updateMedicine(Long id, Medicine m) { m.setId(id); medicineMapper.updateById(m); }

    @Override
    public void deleteMedicine(Long id) { medicineMapper.deleteById(id); }

    @Override
    public Page<Medicine> listMedicines(int page, int size, String keyword) {
        LambdaQueryWrapper<Medicine> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.like(Medicine::getName, keyword);
        return medicineMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    public Map<String, Object> getAppointmentStats() {
        Long total = appointmentMapper.selectCount(null);
        // 已支付：pay_time 不为空（包含 PAID / IN_PROGRESS / COMPLETED 等已支付过的状态）
        Long paid = appointmentMapper.selectCount(
                new LambdaQueryWrapper<Appointment>().isNotNull(Appointment::getPayTime));
        return Map.of("total", total, "paid", paid);
    }

    @Override
    public List<Integer> getAppointmentTrend() {
        LocalDate today = LocalDate.now();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Integer> counts = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            long count = appointmentMapper.selectCount(
                    new LambdaQueryWrapper<Appointment>()
                            .eq(Appointment::getAppointmentDate, date));
            counts.add((int) count);
        }
        return counts;
    }

    @Override
    public Page<Patient> listPatients(int page, int size, String keyword) {
        LambdaQueryWrapper<Patient> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank())
            qw.and(w -> w.like(Patient::getPhone, keyword).or().like(Patient::getName, keyword));
        qw.orderByDesc(Patient::getCreateTime);
        return patientMapper.selectPage(new Page<>(page, size), qw);
    }
}
