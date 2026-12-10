package com.example.smart_medical_system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.*;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AdminService;
import com.example.smart_medical_system.service.DoctorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final DoctorService doctorService;
    private final ScheduleMapper scheduleMapper;

    @PostMapping("/login")
    public Result<?> login(@Valid @RequestBody AdminLoginRequest req) {
        return Result.ok(adminService.login(req));
    }

    @GetMapping("/departments")
    public Result<?> listDepartments(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "20") int size,
                                      @RequestParam(required = false) String keyword) {
        return Result.ok(adminService.listDepartments(page, size, keyword));
    }

    @PostMapping("/departments")
    public Result<?> addDepartment(@RequestBody Department dept) {
        return Result.ok(adminService.addDepartment(dept));
    }

    @PutMapping("/departments/{id}")
    public Result<?> updateDepartment(@PathVariable Long id, @RequestBody Department dept) {
        dept.setId(id);
        adminService.updateDepartment(dept);
        return Result.ok();
    }

    @DeleteMapping("/departments/{id}")
    public Result<?> deleteDepartment(@PathVariable Long id) {
        adminService.deleteDepartment(id);
        return Result.ok();
    }

    @GetMapping("/doctors")
    public Result<?> listDoctors(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  @RequestParam(required = false) Long deptId,
                                  @RequestParam(required = false) String keyword) {
        return Result.ok(doctorService.page(page, size, deptId, keyword));
    }

    @PostMapping("/doctors")
    public Result<?> addDoctor(@RequestBody Doctor doctor) {
        return Result.ok(adminService.addDoctor(doctor));
    }

    @PutMapping("/doctors/{id}")
    public Result<?> updateDoctor(@PathVariable Long id, @RequestBody Doctor doctor) {
        adminService.updateDoctor(id, doctor);
        return Result.ok();
    }

    @PutMapping("/doctors/{id}/status")
    public Result<?> toggleDoctorStatus(@PathVariable Long id) {
        adminService.toggleDoctorStatus(id);
        return Result.ok();
    }

    @GetMapping("/patients")
    public Result<?> listPatients(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   @RequestParam(required = false) String keyword) {
        return Result.ok(adminService.listPatients(page, size, keyword));
    }

    @PutMapping("/patients/{id}/status")
    public Result<?> togglePatientStatus(@PathVariable Long id) {
        adminService.togglePatientStatus(id);
        return Result.ok();
    }

    @GetMapping("/medicines")
    public Result<?> listMedicines(@RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String keyword) {
        return Result.ok(adminService.listMedicines(page, size, keyword));
    }

    @PostMapping("/medicines")
    public Result<?> addMedicine(@RequestBody Medicine medicine) {
        return Result.ok(adminService.addMedicine(medicine));
    }

    @PutMapping("/medicines/{id}")
    public Result<?> updateMedicine(@PathVariable Long id, @RequestBody Medicine medicine) {
        adminService.updateMedicine(id, medicine);
        return Result.ok();
    }

    @DeleteMapping("/medicines/{id}")
    public Result<?> deleteMedicine(@PathVariable Long id) {
        adminService.deleteMedicine(id);
        return Result.ok();
    }

    @GetMapping("/schedules")
    public Result<?> listSchedules(@RequestParam(required = false) Long doctorId,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Schedule> qw =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        if (doctorId != null) qw.eq(Schedule::getDoctorId, doctorId);
        qw.orderByAsc(Schedule::getScheduleDate);
        return Result.ok(scheduleMapper.selectPage(new Page<>(page, size), qw));
    }

    @PostMapping("/schedules")
    public Result<?> addSchedule(@RequestBody Schedule schedule) {
        scheduleMapper.insert(schedule);
        return Result.ok(schedule);
    }

    @PutMapping("/schedules/{id}")
    public Result<?> updateSchedule(@PathVariable Long id, @RequestBody Schedule schedule) {
        schedule.setId(id);
        scheduleMapper.updateById(schedule);
        return Result.ok();
    }

    @GetMapping("/statistics/appointments")
    public Result<?> appointmentStats() {
        return Result.ok(adminService.getAppointmentStats());
    }

    @GetMapping("/statistics/appointments/trend")
    public Result<?> appointmentTrend() {
        return Result.ok(adminService.getAppointmentTrend());
    }
}
