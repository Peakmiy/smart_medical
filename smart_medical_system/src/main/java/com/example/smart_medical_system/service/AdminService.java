package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.AdminLoginRequest;
import com.example.smart_medical_system.dto.AdminScheduleVO;
import com.example.smart_medical_system.dto.BatchDeleteScheduleResponse;
import com.example.smart_medical_system.dto.LoginResponse;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface AdminService {

    LoginResponse login(AdminLoginRequest req);

    Page<Department> listDepartments(int page, int size, String keyword);

    Department addDepartment(Department dept);

    void updateDepartment(Department dept);

    void deleteDepartment(Long id);

    Doctor addDoctor(Doctor doctor);

    void updateDoctor(Long id, Doctor doctor);

    void toggleDoctorStatus(Long id);

    void togglePatientStatus(Long id);

    Medicine addMedicine(Medicine m);

    void updateMedicine(Long id, Medicine m);

    void deleteMedicine(Long id);

    Page<Medicine> listMedicines(int page, int size, String keyword);

    Page<AdminScheduleVO> listSchedules(Long doctorId, String doctorName, LocalDate scheduleDate, int page, int size);

    void deleteSchedule(Long id);

    BatchDeleteScheduleResponse batchDeleteSchedules(List<Long> ids);

    Map<String, Object> getAppointmentStats();

    List<Integer> getAppointmentTrend();

    Page<Patient> listPatients(int page, int size, String keyword);
}
