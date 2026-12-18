package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.AvatarUrlValidator;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.BatchScheduleRequest;
import com.example.smart_medical_system.dto.DoctorLoginRequest;
import com.example.smart_medical_system.dto.DoctorProfileUpdateRequest;
import com.example.smart_medical_system.dto.DoctorScheduleUpdateRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleRequest;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.GenderEnum;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DoctorService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import com.example.smart_medical_system.service.ScheduleManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DoctorServiceImpl implements DoctorService {
    private final DoctorMapper doctorMapper;
    private final ScheduleMapper scheduleMapper;
    private final AppointmentMapper appointmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentStockService appointmentStockService;
    private final ScheduleManagementService scheduleManagementService;

    @Override
    public LoginResponse login(DoctorLoginRequest req) {
        Doctor d = doctorMapper.selectOne(
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getUsername, req.getUsername()));
        if (d == null || !passwordEncoder.matches(req.getPassword(), d.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        if (d.getStatus() == 0) throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        String token = AuthContext.login(AuthContext.ROLE_DOCTOR, d.getId());
        String displayName = (d.getName() != null && !d.getName().isBlank()) ? d.getName().trim() : d.getUsername();
        return new LoginResponse(token, "", d.getId(), displayName, AuthContext.ROLE_DOCTOR, d.getAvatar());
    }

    @Override
    public Doctor getProfile(Long doctorId) {
        return doctorMapper.selectById(doctorId);
    }

    @Override
    @Transactional
    public void updateProfile(Long doctorId, DoctorProfileUpdateRequest req) {
        if (req == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "修改内容不能为空");
        }
        Doctor existing = doctorMapper.selectById(doctorId);
        if (existing == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }

        // 仅白名单字段允许医生自行修改，严禁通过请求体篡改 deptId / title / status / username / password
        Doctor entity = new Doctor();
        entity.setId(doctorId);
        boolean hasNonNullUpdate = false;
        boolean clearAvatar = false;

        if (req.getName() != null) {
            String trimmedName = req.getName().trim();
            if (trimmedName.isEmpty()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "医生姓名不能为空");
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
        if (req.getSpecialty() != null) {
            entity.setSpecialty(req.getSpecialty().trim());
            hasNonNullUpdate = true;
        }
        if (req.getIntro() != null) {
            entity.setIntro(req.getIntro().trim());
            hasNonNullUpdate = true;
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
        if (hasNonNullUpdate || !clearAvatar) {
            doctorMapper.updateById(entity);
        }
        if (clearAvatar) {
            doctorMapper.update(null, new UpdateWrapper<Doctor>()
                    .eq("id", doctorId)
                    .set("avatar", null)
                    .set("update_time", LocalDateTime.now()));
        }
    }

    @Override
    public void changePassword(Long doctorId, PasswordChangeRequest req) {
        if (req == null || req.getOldPassword() == null || req.getOldPassword().isBlank()
                || req.getNewPassword() == null || req.getNewPassword().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请完整填写原密码和新密码");
        }
        String newPassword = req.getNewPassword().trim();
        if (newPassword.length() < 6) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码长度不能少于 6 位");
        }
        Doctor d = doctorMapper.selectById(doctorId);
        if (d == null) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
        }
        if (!passwordEncoder.matches(req.getOldPassword(), d.getPassword()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码错误");
        if (passwordEncoder.matches(newPassword, d.getPassword())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能与原密码相同");
        }
        d.setPassword(passwordEncoder.encode(newPassword));
        doctorMapper.updateById(d);
        AuthContext.logoutAccount(AuthContext.ROLE_DOCTOR, doctorId);
    }

    @Override
    public Page<Schedule> listSchedules(Long doctorId, LocalDate scheduleDate, Integer status, int page, int size) {
        LambdaQueryWrapper<Schedule> qw = new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getDoctorId, doctorId);
        if (scheduleDate != null) {
            qw.eq(Schedule::getScheduleDate, scheduleDate);
        }
        if (status != null) {
            qw.eq(Schedule::getStatus, status);
        }
        qw.orderByAsc(Schedule::getScheduleDate)
                .orderByAsc(Schedule::getPeriod)
                .orderByAsc(Schedule::getId);
        return scheduleMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    @Transactional
    public Schedule addSchedule(Long doctorId, ScheduleRequest req) {
        LocalDate date = parseScheduleDate(req.getScheduleDate(), "排班日期格式不正确");
        if (date.isBefore(LocalDate.now())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能添加过去日期的排班");
        }
        validatePeriodAndCapacity(req.getPeriod(), req.getMaxPatients());
        Long exists = scheduleMapper.selectCount(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getDoctorId, doctorId)
                .eq(Schedule::getScheduleDate, date)
                .eq(Schedule::getPeriod, req.getPeriod()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该日期时段已存在排班");
        }
        Schedule s = new Schedule();
        s.setDoctorId(doctorId);
        s.setScheduleDate(date);
        s.setPeriod(req.getPeriod());
        s.setMaxPatients(req.getMaxPatients());
        s.setReservedCount(0);
        s.setStatus(1);
        scheduleMapper.insert(s);
        scheduleCacheService.evict(doctorId, date);
        appointmentStockService.syncAfterCommit(s.getId());
        return s;
    }

    @Override
    @Transactional
    public void batchSchedule(Long doctorId, BatchScheduleRequest req) {
        LocalDate start = parseScheduleDate(req.getStartDate(), "开始日期格式不正确");
        LocalDate end = parseScheduleDate(req.getEndDate(), "结束日期格式不正确");
        if (end.isBefore(start)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(start, end) > 90) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "批量排班日期跨度不能超过 90 天");
        }
        validatePeriodAndCapacity(req.getPeriod(), req.getMaxPatients());
        List<LocalDate> insertedDates = new ArrayList<>();
        List<Long> insertedIds = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (d.isBefore(LocalDate.now())) continue;
            if (req.getWeekDays() != null && !req.getWeekDays().isEmpty()
                    && !req.getWeekDays().contains(d.getDayOfWeek().getValue())) {
                continue;
            }
            Long exists = scheduleMapper.selectCount(new LambdaQueryWrapper<Schedule>()
                    .eq(Schedule::getDoctorId, doctorId)
                    .eq(Schedule::getScheduleDate, d)
                    .eq(Schedule::getPeriod, req.getPeriod()));
            if (exists != null && exists > 0) {
                continue;
            }
            Schedule s = new Schedule();
            s.setDoctorId(doctorId);
            s.setScheduleDate(d);
            s.setPeriod(req.getPeriod());
            s.setMaxPatients(req.getMaxPatients());
            s.setReservedCount(0);
            s.setStatus(1);
            scheduleMapper.insert(s);
            insertedDates.add(d);
            if (s.getId() != null) {
                insertedIds.add(s.getId());
            }
        }
        scheduleCacheService.evictDatesForDoctor(doctorId, insertedDates);
        for (Long scheduleId : insertedIds) {
            appointmentStockService.syncAfterCommit(scheduleId);
        }
    }

    @Override
    public ScheduleImpactVO getScheduleImpact(Long doctorId, Long scheduleId) {
        return scheduleManagementService.getSuspendImpact(scheduleId, doctorId);
    }

    @Override
    @Transactional
    public ScheduleUpdateResultVO updateSchedule(Long doctorId, Long scheduleId, DoctorScheduleUpdateRequest req) {
        if (req == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "修改内容不能为空");
        }
        AdminScheduleRequest mapped = new AdminScheduleRequest();
        mapped.setScheduleDate(req.getScheduleDate());
        mapped.setPeriod(req.getPeriod());
        mapped.setMaxPatients(req.getMaxPatients());
        mapped.setStatus(req.getStatus());
        mapped.setSuspendReason(req.getSuspendReason());
        return scheduleManagementService.updateSchedule(scheduleId, mapped, doctorId, false);
    }

    @Override
    @Transactional
    public void deleteSchedule(Long doctorId, Long scheduleId) {
        scheduleManagementService.deleteSchedule(scheduleId, doctorId);
    }

    private LocalDate parseScheduleDate(String raw, String errMsg) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, errMsg);
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, errMsg);
        }
    }

    private void validatePeriodAndCapacity(String period, Integer maxPatients) {
        if (!PeriodEnum.isValid(period)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "排班时段仅支持 AM 或 PM");
        }
        if (maxPatients == null || maxPatients <= 0 || maxPatients > 500) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "最大接诊人数需在 1~500 之间");
        }
    }

    @Override
    public Page<Doctor> page(int page, int size, Long deptId, String keyword) {
        LambdaQueryWrapper<Doctor> qw = new LambdaQueryWrapper<>();
        if (deptId != null) qw.eq(Doctor::getDeptId, deptId);
        if (keyword != null && !keyword.isBlank())
            qw.and(w -> w.like(Doctor::getName, keyword).or().like(Doctor::getSpecialty, keyword));
        qw.orderByAsc(Doctor::getDeptId);
        return doctorMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    public List<Doctor> listActiveByDept(Long deptId) {
        return doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>()
                        .eq(Doctor::getDeptId, deptId)
                        .eq(Doctor::getStatus, 1));
    }

    @Override
    public Doctor getById(Long id) {
        return doctorMapper.selectById(id);
    }

    @Override
    public Page<Doctor> listActive(int page, int size) {
        return doctorMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getStatus, 1));
    }

    @Override
    public List<Doctor> searchActive(String keyword) {
        return doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>()
                        .and(w -> w.like(Doctor::getName, keyword)
                                .or().like(Doctor::getSpecialty, keyword))
                        .eq(Doctor::getStatus, 1));
    }

    @Override
    public List<Integer> getAppointmentTrend(Long doctorId) {
        LocalDate today = LocalDate.now();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Integer> counts = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            long count = appointmentMapper.selectCount(
                    new LambdaQueryWrapper<Appointment>()
                            .eq(Appointment::getDoctorId, doctorId)
                            .eq(Appointment::getAppointmentDate, date));
            counts.add((int) count);
        }
        return counts;
    }
}
