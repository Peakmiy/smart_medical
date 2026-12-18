package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface AdminService {

    LoginResponse login(AdminLoginRequest req);

    Page<Department> listDepartments(int page, int size, String keyword);

    Department addDepartment(AdminDepartmentRequest req);

    void updateDepartment(Long id, AdminDepartmentRequest req);

    void deleteDepartment(Long id);

    Doctor addDoctor(AdminDoctorRequest req);

    void updateDoctor(Long id, AdminDoctorRequest req);

    void toggleDoctorStatus(Long id);

    void togglePatientStatus(Long id);

    Medicine addMedicine(AdminMedicineRequest req);

    void updateMedicine(Long id, AdminMedicineRequest req);

    void toggleMedicineStatus(Long id);

    void deleteMedicine(Long id);

    Page<Medicine> listMedicines(int page, int size, String keyword);

    Page<Medicine> listMedicines(int page, int size, String keyword, Integer status);

    Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, int page, int size);

    Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, Integer status, int page, int size);

    Schedule addSchedule(AdminScheduleRequest req);

    ScheduleImpactVO getScheduleImpact(Long id);

    ScheduleUpdateResultVO updateSchedule(Long id, AdminScheduleRequest req);

    void deleteSchedule(Long id);

    BatchDeleteScheduleResponse batchDeleteSchedules(List<Long> ids);

    Map<String, Object> getAppointmentStats();

    List<Integer> getAppointmentTrend();

    Page<Patient> listPatients(int page, int size, String keyword);
}
