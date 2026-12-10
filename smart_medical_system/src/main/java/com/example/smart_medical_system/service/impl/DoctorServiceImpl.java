package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.JwtUtils;
import com.example.smart_medical_system.dto.BatchScheduleRequest;
import com.example.smart_medical_system.dto.DoctorLoginRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.ScheduleRequest;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.DoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
    private final JwtUtils jwtUtils;

    @Override
    public LoginResponse login(DoctorLoginRequest req) {
        Doctor d = doctorMapper.selectOne(
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getUsername, req.getUsername()));
        if (d == null || !passwordEncoder.matches(req.getPassword(), d.getPassword()))
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        if (d.getStatus() == 0) throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        String token = jwtUtils.generateToken(d.getId(), "DOCTOR");
        String refresh = jwtUtils.generateRefreshToken(d.getId(), "DOCTOR");
        return new LoginResponse(token, refresh, d.getId(), d.getName(), "DOCTOR");
    }

    @Override
    public Doctor getProfile(Long doctorId) {
        return doctorMapper.selectById(doctorId);
    }

    @Override
    public void updateProfile(Long doctorId, Doctor update) {
        update.setId(doctorId);
        update.setUsername(null);
        update.setPassword(null);
        doctorMapper.updateById(update);
    }

    @Override
    public void changePassword(Long doctorId, PasswordChangeRequest req) {
        Doctor d = doctorMapper.selectById(doctorId);
        if (!passwordEncoder.matches(req.getOldPassword(), d.getPassword()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码错误");
        d.setPassword(passwordEncoder.encode(req.getNewPassword()));
        doctorMapper.updateById(d);
    }

    @Override
    public Schedule addSchedule(Long doctorId, ScheduleRequest req) {
        Schedule s = new Schedule();
        s.setDoctorId(doctorId);
        s.setScheduleDate(LocalDate.parse(req.getScheduleDate()));
        s.setPeriod(req.getPeriod());
        s.setMaxPatients(req.getMaxPatients());
        s.setReservedCount(0);
        s.setStatus(1);
        scheduleMapper.insert(s);
        return s;
    }

    @Override
    public void batchSchedule(Long doctorId, BatchScheduleRequest req) {
        LocalDate start = LocalDate.parse(req.getStartDate());
        LocalDate end = LocalDate.parse(req.getEndDate());
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (req.getWeekDays() != null && !req.getWeekDays().contains(d.getDayOfWeek().getValue()))
                continue;
            Schedule s = new Schedule();
            s.setDoctorId(doctorId);
            s.setScheduleDate(d);
            s.setPeriod(req.getPeriod());
            s.setMaxPatients(req.getMaxPatients());
            s.setReservedCount(0);
            s.setStatus(1);
            scheduleMapper.insert(s);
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
