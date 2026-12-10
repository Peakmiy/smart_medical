package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AppointmentServiceImpl implements AppointmentService {
    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final DepartmentMapper departmentMapper;
    private final ConsultationMapper consultationMapper;

    @Override
    @Transactional
    public Appointment create(Long patientId, AppointmentCreateRequest req) {
        Schedule schedule = scheduleMapper.selectById(req.getScheduleId());
        if (schedule == null || schedule.getStatus() == 0)
            throw new BusinessException(ErrorCode.BAD_REQUEST, "号源不可用");
        if (schedule.getReservedCount() >= schedule.getMaxPatients())
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "该时段号源已满");

        Appointment appt = new Appointment();
        appt.setPatientId(patientId);
        appt.setDoctorId(req.getDoctorId());
        appt.setScheduleId(req.getScheduleId());
        appt.setAppointmentDate(LocalDate.parse(req.getAppointmentDate()));
        appt.setPeriod(req.getPeriod());
        appt.setStatus("UNPAID");
        appointmentMapper.insert(appt);

        // 数据库乐观锁：原子递增已预约数，只有在有剩余号源时才成功
        int rows = scheduleMapper.update(null, new LambdaUpdateWrapper<Schedule>()
                .eq(Schedule::getId, req.getScheduleId())
                .eq(Schedule::getStatus, 1)
                .lt(Schedule::getReservedCount, schedule.getMaxPatients())
                .setSql("reserved_count = reserved_count + 1"));
        if (rows == 0) {
            // 库存不足，回滚事务（ appointments 表也不会保留脏数据）
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "该时段号源已满");
        }

        return appt;
    }

    @Override
    public void pay(Long appointmentId, Long patientId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getPatientId().equals(patientId))
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        if (!"UNPAID".equals(appt.getStatus()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约状态不可支付");
        appt.setStatus("PAID");
        appt.setPayTime(LocalDateTime.now());
        appointmentMapper.updateById(appt);
    }

    @Override
    public void cancel(Long appointmentId, Long patientId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getPatientId().equals(patientId))
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        if ("COMPLETED".equals(appt.getStatus()) || "CANCELLED".equals(appt.getStatus()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已完成或已取消的预约无法再次取消");
        appt.setStatus("CANCELLED");
        appointmentMapper.updateById(appt);
        Schedule schedule = scheduleMapper.selectById(appt.getScheduleId());
        if (schedule != null && schedule.getReservedCount() > 0) {
            schedule.setReservedCount(schedule.getReservedCount() - 1);
            scheduleMapper.updateById(schedule);
        }
    }

    @Override
    public Page<Appointment> listByPatient(Long patientId, String status, int page, int size) {
        LambdaQueryWrapper<Appointment> qw = new LambdaQueryWrapper<>();
        qw.eq(Appointment::getPatientId, patientId);
        if (status != null && !status.isBlank()) qw.eq(Appointment::getStatus, status);
        qw.orderByDesc(Appointment::getCreateTime);
        return appointmentMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    public Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, int page, int size) {
        Page<Appointment> p = listByPatient(patientId, status, page, size);
        List<Appointment> records = p.getRecords();
        if (records.isEmpty()) {
            return new Page<>(p.getCurrent(), p.getSize(), p.getTotal());
        }
        List<Long> doctorIds = records.stream().map(Appointment::getDoctorId).distinct().collect(Collectors.toList());
        Map<Long, Doctor> doctorMap = doctorMapper.selectBatchIds(doctorIds).stream()
                .collect(Collectors.toMap(Doctor::getId, d -> d));
        Map<Long, String> deptNameMap = new HashMap<>();
        doctorMap.values().stream()
                .map(Doctor::getDeptId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .forEach(deptId -> {
                    Department d = departmentMapper.selectById(deptId);
                    if (d != null) deptNameMap.put(deptId, d.getName());
                });
        Page<AppointmentVO> voPage = new Page<>(p.getCurrent(), p.getSize(), p.getTotal());
        voPage.setRecords(records.stream().map(a -> {
            Doctor doc = doctorMap.get(a.getDoctorId());
            String dName = doc == null ? null : doc.getName();
            String title = doc == null ? null : doc.getTitle();
            String deptName = doc == null ? null : deptNameMap.get(doc.getDeptId());
            return AppointmentVO.from(a, dName, title, deptName);
        }).collect(Collectors.toList()));
        return voPage;
    }

    @Override
    public Page<Appointment> listByDoctor(Long doctorId, String status, int page, int size) {
        LambdaQueryWrapper<Appointment> qw = new LambdaQueryWrapper<>();
        qw.eq(Appointment::getDoctorId, doctorId);
        if (status != null && !status.isBlank()) qw.eq(Appointment::getStatus, status);
        qw.orderByDesc(Appointment::getCreateTime);
        return appointmentMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    @Transactional
    public void confirmAppointment(Long appointmentId, Long doctorId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getDoctorId().equals(doctorId))
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        if (!"PAID".equals(appt.getStatus()))
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预约需先支付");
        appt.setStatus("IN_PROGRESS");
        appointmentMapper.updateById(appt);

        Consultation c = new Consultation();
        c.setAppointmentId(appointmentId);
        c.setPatientId(appt.getPatientId());
        c.setDoctorId(doctorId);
        c.setStatus("IN_PROGRESS");
        c.setStartTime(LocalDateTime.now());
        consultationMapper.insert(c);
    }

    @Override
    public Appointment getById(Long id) {
        return appointmentMapper.selectById(id);
    }
}
