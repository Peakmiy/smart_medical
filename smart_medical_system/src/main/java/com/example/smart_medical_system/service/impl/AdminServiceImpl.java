package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AdminLoginRequest;
import com.example.smart_medical_system.dto.AdminScheduleVO;
import com.example.smart_medical_system.dto.BatchDeleteScheduleResponse;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.entity.Admin;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.GenderEnum;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AdminService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {
    private final AdminMapper adminMapper;
    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;
    private final PatientMapper patientMapper;
    private final MedicineMapper medicineMapper;
    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final PasswordEncoder passwordEncoder;
    private final DepartmentCacheService departmentCacheService;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentStockService appointmentStockService;

    private void evictDepartmentCache() {
        departmentCacheService.evict();
    }

    @Override
    public LoginResponse login(AdminLoginRequest req) {
        Admin a = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>().eq(Admin::getUsername, req.getUsername()));
        if (a == null || !passwordEncoder.matches(req.getPassword(), a.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        String token = AuthContext.login(AuthContext.ROLE_ADMIN, a.getId());
        return new LoginResponse(token, "", a.getId(), a.getUsername(), AuthContext.ROLE_ADMIN);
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
        if (doctor.getPassword() == null || doctor.getPassword().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请设置初始登录密码");
        }
        String rawPassword = doctor.getPassword().trim();
        if (rawPassword.length() < 6) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "密码长度不能少于 6 位");
        }
        doctor.setPassword(passwordEncoder.encode(rawPassword));
        if (doctor.getGender() == null) {
            doctor.setGender(GenderEnum.UNKNOWN.getCode());
        } else if (!GenderEnum.isValid(doctor.getGender())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "性别参数无效");
        }
        doctor.setStatus(1);
        doctorMapper.insert(doctor);
        return doctor;
    }

    @Override
    public void updateDoctor(Long id, Doctor doctor) {
        Doctor existing = doctorMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }
        if (doctor.getGender() != null && !GenderEnum.isValid(doctor.getGender())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "性别参数无效");
        }
        doctor.setId(id);
        boolean passwordChanged = false;
        if (doctor.getPassword() != null && !doctor.getPassword().isBlank()) {
            String rawPassword = doctor.getPassword().trim();
            if (rawPassword.length() < 6) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "密码长度不能少于 6 位");
            }
            doctor.setPassword(passwordEncoder.encode(rawPassword));
            passwordChanged = true;
        } else {
            doctor.setPassword(null);
        }
        doctorMapper.updateById(doctor);
        if (passwordChanged) {
            AuthContext.logoutAccount(AuthContext.ROLE_DOCTOR, id);
        }
    }

    @Override
    public void toggleDoctorStatus(Long id) {
        Doctor d = doctorMapper.selectById(id);
        d.setStatus(d.getStatus() == 1 ? 0 : 1);
        doctorMapper.updateById(d);
        if (d.getStatus() == 0) {
            AuthContext.logoutAccount(AuthContext.ROLE_DOCTOR, id);
        }
    }

    @Override
    public void togglePatientStatus(Long id) {
        Patient p = patientMapper.selectById(id);
        p.setStatus(p.getStatus() == 1 ? 0 : 1);
        patientMapper.updateById(p);
        if (p.getStatus() == 0) {
            AuthContext.logoutAccount(AuthContext.ROLE_PATIENT, id);
        }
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
    public Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, int page, int size) {
        LambdaQueryWrapper<Schedule> qw = new LambdaQueryWrapper<>();
        if (doctorId != null) {
            qw.eq(Schedule::getDoctorId, doctorId);
        }
        if (doctorName != null && !doctorName.isBlank()) {
            String trimmedName = doctorName.trim();
            List<Doctor> matchedDoctors = doctorMapper.selectList(
                    new LambdaQueryWrapper<Doctor>().like(Doctor::getName, trimmedName));
            if (matchedDoctors.isEmpty()) {
                Page<AdminScheduleVO> emptyPage = new Page<>(page, size, 0);
                emptyPage.setRecords(Collections.emptyList());
                return emptyPage;
            }
            List<Long> matchedDoctorIds = matchedDoctors.stream()
                    .map(Doctor::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            qw.in(Schedule::getDoctorId, matchedDoctorIds);
        }
        if (scheduleDate != null) {
            qw.eq(Schedule::getScheduleDate, scheduleDate);
        }
        qw.orderByAsc(Schedule::getScheduleDate)
                .orderByAsc(Schedule::getPeriod)
                .orderByAsc(Schedule::getId);

        Page<Schedule> schedulePage = scheduleMapper.selectPage(new Page<>(page, size), qw);
        List<Schedule> records = schedulePage.getRecords();
        Page<AdminScheduleVO> voPage = new Page<>(schedulePage.getCurrent(), schedulePage.getSize(), schedulePage.getTotal());
        if (records == null || records.isEmpty()) {
            voPage.setRecords(Collections.emptyList());
            return voPage;
        }

        List<Long> doctorIds = records.stream()
                .map(Schedule::getDoctorId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Doctor> doctorMap = doctorIds.isEmpty()
                ? Collections.emptyMap()
                : doctorMapper.selectBatchIds(doctorIds).stream()
                .collect(Collectors.toMap(Doctor::getId, d -> d, (a, b) -> a));

        List<Long> deptIds = doctorMap.values().stream()
                .map(Doctor::getDeptId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, String> deptNameMap = deptIds.isEmpty()
                ? Collections.emptyMap()
                : departmentMapper.selectBatchIds(deptIds).stream()
                .collect(Collectors.toMap(Department::getId, Department::getName, (a, b) -> a));

        List<AdminScheduleVO> voRecords = records.stream().map(s -> {
            Doctor doc = doctorMap.get(s.getDoctorId());
            String docName = doc == null ? null : doc.getName();
            String deptName = (doc == null || doc.getDeptId() == null) ? null : deptNameMap.get(doc.getDeptId());
            return AdminScheduleVO.from(s, docName, deptName);
        }).collect(Collectors.toList());
        voPage.setRecords(voRecords);
        return voPage;
    }

    @Override
    @Transactional
    public void deleteSchedule(Long id) {
        Schedule schedule = scheduleMapper.selectById(id);
        if (schedule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "排班记录不存在");
        }
        if (hasActiveAppointments(schedule)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班存在有效预约记录，无法删除");
        }
        if (!detachCancelledAndDeleteSchedule(id)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班存在有效预约记录，无法删除");
        }
        scheduleCacheService.evict(schedule.getDoctorId(), schedule.getScheduleDate());
        appointmentStockService.evictAfterCommit(id);
    }

    @Override
    @Transactional
    public BatchDeleteScheduleResponse batchDeleteSchedules(List<Long> ids) {
        if (ids == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择要删除的排班");
        }
        List<Long> uniqueIds = ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (uniqueIds.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择要删除的排班");
        }

        int deletedCount = 0;
        List<Long> skippedIds = new ArrayList<>();
        List<Schedule> deletedSchedules = new ArrayList<>();
        for (Long id : uniqueIds) {
            Schedule schedule = scheduleMapper.selectById(id);
            if (schedule == null) {
                continue;
            }
            if (hasActiveAppointments(schedule)) {
                skippedIds.add(id);
                continue;
            }
            if (detachCancelledAndDeleteSchedule(id)) {
                deletedCount++;
                deletedSchedules.add(schedule);
            } else {
                skippedIds.add(id);
            }
        }
        scheduleCacheService.evictBatch(deletedSchedules);
        appointmentStockService.evictBatchAfterCommit(
                deletedSchedules.stream().map(Schedule::getId).filter(Objects::nonNull).collect(Collectors.toList()));
        return new BatchDeleteScheduleResponse(deletedCount, skippedIds.size(), skippedIds);
    }

    private boolean hasActiveAppointments(Schedule schedule) {
        if (schedule.getReservedCount() != null && schedule.getReservedCount() > 0) {
            return true;
        }
        Long activeCount = appointmentMapper.selectCount(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getScheduleId, schedule.getId())
                        .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode()));
        return activeCount != null && activeCount > 0;
    }

    private boolean detachCancelledAndDeleteSchedule(Long scheduleId) {
        appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                .eq(Appointment::getScheduleId, scheduleId)
                .eq(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                .set(Appointment::getScheduleId, null));
        int deleted = scheduleMapper.delete(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getId, scheduleId)
                .and(w -> w.eq(Schedule::getReservedCount, 0).or().isNull(Schedule::getReservedCount)));
        return deleted > 0;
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
