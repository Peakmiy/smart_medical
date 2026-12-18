package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.AvatarUrlValidator;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AdminDepartmentRequest;
import com.example.smart_medical_system.dto.AdminDoctorRequest;
import com.example.smart_medical_system.dto.AdminLoginRequest;
import com.example.smart_medical_system.dto.AdminMedicineRequest;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.AdminScheduleVO;
import com.example.smart_medical_system.dto.BatchDeleteScheduleResponse;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;
import com.example.smart_medical_system.entity.Admin;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.GenderEnum;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.mapper.AdminMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AdminService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import com.example.smart_medical_system.service.ScheduleManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
    private final PrescriptionMapper prescriptionMapper;
    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final PasswordEncoder passwordEncoder;
    private final DepartmentCacheService departmentCacheService;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentStockService appointmentStockService;
    private final AppointmentProperties appointmentProperties;
    private final ScheduleManagementService scheduleManagementService;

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
    public Department addDepartment(AdminDepartmentRequest req) {
        Department dept = new Department();
        dept.setName(req.getName().trim());
        dept.setDescription(req.getDescription() == null ? null : req.getDescription().trim());
        dept.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        departmentMapper.insert(dept);
        evictDepartmentCache();
        return dept;
    }

    @Override
    @Transactional
    public void updateDepartment(Long id, AdminDepartmentRequest req) {
        Department existing = departmentMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "科室不存在");
        }
        Department dept = new Department();
        dept.setId(id);
        dept.setName(req.getName().trim());
        dept.setDescription(req.getDescription() == null ? null : req.getDescription().trim());
        if (req.getSortOrder() != null) {
            dept.setSortOrder(req.getSortOrder());
        }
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
    public Doctor addDoctor(AdminDoctorRequest req) {
        if (req.getPassword() == null || req.getPassword().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请设置初始登录密码");
        }
        String rawPassword = req.getPassword().trim();
        if (rawPassword.length() < 6) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "密码长度不能少于 6 位");
        }
        if (req.getGender() != null && !GenderEnum.isValid(req.getGender())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "性别参数无效");
        }
        Doctor doctor = new Doctor();
        doctor.setDeptId(req.getDeptId());
        doctor.setUsername(req.getUsername().trim());
        doctor.setPassword(passwordEncoder.encode(rawPassword));
        doctor.setName(req.getName().trim());
        doctor.setGender(req.getGender() == null ? GenderEnum.UNKNOWN.getCode() : req.getGender());
        doctor.setTitle(req.getTitle() == null ? null : req.getTitle().trim());
        doctor.setConsultationFee(resolveAdminDoctorFee(req.getConsultationFee(), doctor.getTitle()));
        doctor.setSpecialty(req.getSpecialty() == null ? null : req.getSpecialty().trim());
        doctor.setIntro(req.getIntro() == null ? null : req.getIntro().trim());
        String normalizedAvatar = AvatarUrlValidator.normalizeAndValidate(req.getAvatar());
        doctor.setAvatar((normalizedAvatar == null || normalizedAvatar.isEmpty()) ? null : normalizedAvatar);
        doctor.setStatus(1);
        doctorMapper.insert(doctor);
        return doctor;
    }

    @Override
    @Transactional
    public void updateDoctor(Long id, AdminDoctorRequest req) {
        Doctor existing = doctorMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }
        if (req.getGender() != null && !GenderEnum.isValid(req.getGender())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "性别参数无效");
        }
        Doctor doctor = new Doctor();
        doctor.setId(id);
        doctor.setDeptId(req.getDeptId());
        doctor.setUsername(req.getUsername().trim());
        doctor.setName(req.getName().trim());
        doctor.setGender(req.getGender());
        doctor.setTitle(req.getTitle() == null ? null : req.getTitle().trim());
        if (req.getConsultationFee() != null) {
            doctor.setConsultationFee(normalizeDoctorFee(req.getConsultationFee()));
        } else if (existing.getConsultationFee() == null) {
            doctor.setConsultationFee(appointmentProperties.resolveDefaultFeeByTitle(doctor.getTitle()));
        }
        doctor.setSpecialty(req.getSpecialty() == null ? null : req.getSpecialty().trim());
        doctor.setIntro(req.getIntro() == null ? null : req.getIntro().trim());
        String normalizedAvatar = AvatarUrlValidator.normalizeAndValidate(req.getAvatar());
        boolean clearAvatar = normalizedAvatar != null && normalizedAvatar.isEmpty();
        if (normalizedAvatar != null && !clearAvatar) {
            doctor.setAvatar(normalizedAvatar);
        }
        boolean passwordChanged = false;
        if (req.getPassword() != null && !req.getPassword().isBlank()) {
            String rawPassword = req.getPassword().trim();
            if (rawPassword.length() < 6) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "密码长度不能少于 6 位");
            }
            doctor.setPassword(passwordEncoder.encode(rawPassword));
            passwordChanged = true;
        }
        doctorMapper.updateById(doctor);
        if (clearAvatar) {
            doctorMapper.update(null, new UpdateWrapper<Doctor>()
                    .eq("id", id)
                    .set("avatar", null)
                    .set("update_time", LocalDateTime.now()));
        }
        if (passwordChanged) {
            AuthContext.logoutAccount(AuthContext.ROLE_DOCTOR, id);
        }
    }

    @Override
    public void toggleDoctorStatus(Long id) {
        Doctor d = doctorMapper.selectById(id);
        if (d == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }
        d.setStatus(Integer.valueOf(1).equals(d.getStatus()) ? 0 : 1);
        doctorMapper.updateById(d);
        if (d.getStatus() == 0) {
            AuthContext.logoutAccount(AuthContext.ROLE_DOCTOR, id);
        }
    }

    @Override
    public void togglePatientStatus(Long id) {
        Patient p = patientMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND);
        }
        p.setStatus(Integer.valueOf(1).equals(p.getStatus()) ? 0 : 1);
        patientMapper.updateById(p);
        if (p.getStatus() == 0) {
            AuthContext.logoutAccount(AuthContext.ROLE_PATIENT, id);
        }
    }

    @Override
    public Medicine addMedicine(AdminMedicineRequest req) {
        int stock = req.getStock() == null ? 100 : req.getStock();
        if (stock < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "库存数量不能为负数");
        }
        int status = req.getStatus() == null ? 1 : req.getStatus();
        if (status != 0 && status != 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "药品状态仅支持 0（下架）或 1（上架）");
        }
        Medicine m = new Medicine();
        m.setName(req.getName().trim());
        m.setSpecification(req.getSpecification() == null ? null : req.getSpecification().trim());
        m.setManufacturer(req.getManufacturer() == null ? null : req.getManufacturer().trim());
        m.setReferencePrice(req.getReferencePrice() == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : req.getReferencePrice().setScale(2, RoundingMode.HALF_UP));
        m.setStock(stock);
        m.setStatus(status);
        medicineMapper.insert(m);
        return m;
    }

    @Override
    public void updateMedicine(Long id, AdminMedicineRequest req) {
        Medicine existing = medicineMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "药品不存在");
        }
        if (req.getStock() != null && req.getStock() < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "库存数量不能为负数");
        }
        if (req.getStatus() != null && req.getStatus() != 0 && req.getStatus() != 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "药品状态仅支持 0（下架）或 1（上架）");
        }
        Medicine m = new Medicine();
        m.setId(id);
        m.setName(req.getName().trim());
        m.setSpecification(req.getSpecification() == null ? null : req.getSpecification().trim());
        m.setManufacturer(req.getManufacturer() == null ? null : req.getManufacturer().trim());
        m.setReferencePrice(req.getReferencePrice() == null
                ? existing.getReferencePrice()
                : req.getReferencePrice().setScale(2, RoundingMode.HALF_UP));
        if (req.getStock() != null) {
            m.setStock(req.getStock());
        }
        if (req.getStatus() != null) {
            m.setStatus(req.getStatus());
        }
        medicineMapper.updateById(m);
    }

    @Override
    public void toggleMedicineStatus(Long id) {
        Medicine m = medicineMapper.selectById(id);
        if (m == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "药品不存在");
        }
        m.setStatus(Integer.valueOf(1).equals(m.getStatus()) ? 0 : 1);
        medicineMapper.updateById(m);
    }

    @Override
    public void deleteMedicine(Long id) {
        Medicine existing = medicineMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "药品不存在");
        }
        Long usedCount = prescriptionMapper.selectCount(
                new LambdaQueryWrapper<Prescription>().eq(Prescription::getMedicineId, id));
        if (usedCount != null && usedCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该药品已被处方引用，无法删除；如需停用请执行下架操作");
        }
        medicineMapper.deleteById(id);
    }

    @Override
    public Page<Medicine> listMedicines(int page, int size, String keyword) {
        return listMedicines(page, size, keyword, null);
    }

    @Override
    public Page<Medicine> listMedicines(int page, int size, String keyword, Integer status) {
        LambdaQueryWrapper<Medicine> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            qw.and(w -> w.like(Medicine::getName, trimmed)
                    .or()
                    .like(Medicine::getManufacturer, trimmed));
        }
        if (status != null) {
            qw.eq(Medicine::getStatus, status);
        }
        qw.orderByDesc(Medicine::getStatus).orderByAsc(Medicine::getId);
        return medicineMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    public Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, int page, int size) {
        return listSchedules(doctorId, doctorName, scheduleDate, null, page, size);
    }

    @Override
    public Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, Integer status, int page, int size) {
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
        if (status != null) {
            qw.eq(Schedule::getStatus, status);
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
    public Schedule addSchedule(AdminScheduleRequest req) {
        if (req == null || req.getDoctorId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择排班医生");
        }
        if (req.getScheduleDate() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择排班日期");
        }
        if (req.getScheduleDate().isBefore(LocalDate.now())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能添加过去日期的排班");
        }
        if (!PeriodEnum.isValid(req.getPeriod())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "排班时段仅支持 AM 或 PM");
        }
        int maxPatients = req.getMaxPatients() == null ? 20 : req.getMaxPatients();
        if (maxPatients < 1 || maxPatients > 500) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "最大接诊人数需在 1~500 之间");
        }
        Doctor doctor = doctorMapper.selectById(req.getDoctorId());
        if (doctor == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }
        Long exists = scheduleMapper.selectCount(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getDoctorId, req.getDoctorId())
                .eq(Schedule::getScheduleDate, req.getScheduleDate())
                .eq(Schedule::getPeriod, req.getPeriod()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该医生在该日期时段已存在排班");
        }

        Schedule schedule = new Schedule();
        schedule.setDoctorId(req.getDoctorId());
        schedule.setScheduleDate(req.getScheduleDate());
        schedule.setPeriod(req.getPeriod());
        schedule.setMaxPatients(maxPatients);
        schedule.setReservedCount(0);
        schedule.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        scheduleMapper.insert(schedule);
        scheduleCacheService.evict(schedule.getDoctorId(), schedule.getScheduleDate());
        appointmentStockService.syncAfterCommit(schedule.getId());
        return schedule;
    }

    @Override
    public ScheduleImpactVO getScheduleImpact(Long id) {
        return scheduleManagementService.getSuspendImpact(id, null);
    }

    @Override
    @Transactional
    public ScheduleUpdateResultVO updateSchedule(Long id, AdminScheduleRequest req) {
        return scheduleManagementService.updateSchedule(id, req, null, true);
    }

    @Override
    @Transactional
    public void deleteSchedule(Long id) {
        scheduleManagementService.deleteSchedule(id, null);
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
        // 已支付（有效）：pay_time 不为空且未被取消退款
        Long paid = appointmentMapper.selectCount(
                new LambdaQueryWrapper<Appointment>()
                        .isNotNull(Appointment::getPayTime)
                        .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode()));
        return Map.of("total", total, "paid", paid);
    }

    private BigDecimal resolveAdminDoctorFee(BigDecimal requestedFee, String title) {
        if (requestedFee != null) {
            return normalizeDoctorFee(requestedFee);
        }
        return appointmentProperties.resolveDefaultFeeByTitle(title);
    }

    private BigDecimal normalizeDoctorFee(BigDecimal fee) {
        if (fee.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "挂号费不能小于 0 元");
        }
        return fee.setScale(2, RoundingMode.HALF_UP);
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
