package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.BatchScheduleRequest;
import com.example.smart_medical_system.dto.DoctorLoginRequest;
import com.example.smart_medical_system.dto.DoctorProfileUpdateRequest;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.dto.PasswordChangeRequest;
import com.example.smart_medical_system.dto.ScheduleRequest;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;

import java.util.List;

public interface DoctorService {

    LoginResponse login(DoctorLoginRequest req);

    Doctor getProfile(Long doctorId);

    void updateProfile(Long doctorId, DoctorProfileUpdateRequest req);

    void changePassword(Long doctorId, PasswordChangeRequest req);

    Schedule addSchedule(Long doctorId, ScheduleRequest req);

    void batchSchedule(Long doctorId, BatchScheduleRequest req);

    Page<Doctor> page(int page, int size, Long deptId, String keyword);

    List<Doctor> listActiveByDept(Long deptId);

    Doctor getById(Long id);

    Page<Doctor> listActive(int page, int size);

    List<Doctor> searchActive(String keyword);

    List<Integer> getAppointmentTrend(Long doctorId);
}
