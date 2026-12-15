package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.*;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AdminService;
import com.example.smart_medical_system.service.AdminStatisticsService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DoctorService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final AdminStatisticsService adminStatisticsService;
    private final DoctorService doctorService;
    private final ScheduleMapper scheduleMapper;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentStockService appointmentStockService;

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
                                    @RequestParam(required = false) String doctorName,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate scheduleDate,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return Result.ok(adminService.listSchedules(doctorId, doctorName, scheduleDate, page, size));
    }

    @PostMapping("/schedules")
    public Result<?> addSchedule(@RequestBody Schedule schedule) {
        scheduleMapper.insert(schedule);
        scheduleCacheService.evict(schedule.getDoctorId(), schedule.getScheduleDate());
        appointmentStockService.syncAfterCommit(schedule.getId());
        return Result.ok(schedule);
    }

    @PutMapping("/schedules/{id}")
    public Result<?> updateSchedule(@PathVariable Long id, @RequestBody Schedule schedule) {
        Schedule before = scheduleMapper.selectById(id);
        schedule.setId(id);
        scheduleMapper.updateById(schedule);
        List<Schedule> affected = new ArrayList<>(2);
        if (before != null) affected.add(before);
        affected.add(schedule);
        scheduleCacheService.evictBatch(affected);
        appointmentStockService.syncAfterCommit(id);
        return Result.ok();
    }

    @PostMapping("/schedules/stock/sync")
    public Result<?> syncScheduleStock(@RequestParam(required = false) Long scheduleId) {
        if (scheduleId != null) {
            boolean synced = appointmentStockService.syncSchedule(scheduleId);
            return Result.ok(Map.of("scheduleId", scheduleId, "synced", synced, "syncedCount", synced ? 1 : 0));
        }
        int syncedCount = appointmentStockService.syncAllActiveSchedules();
        return Result.ok(Map.of("syncedCount", syncedCount));
    }

    @DeleteMapping("/schedules/{id}")
    public Result<?> deleteSchedule(@PathVariable Long id) {
        adminService.deleteSchedule(id);
        return Result.ok();
    }

    @PostMapping("/schedules/batch-delete")
    public Result<?> batchDeleteSchedules(@Valid @RequestBody BatchDeleteScheduleRequest req) {
        return Result.ok(adminService.batchDeleteSchedules(req.getIds()));
    }

    @GetMapping("/statistics/appointments")
    public Result<?> appointmentStats() {
        return Result.ok(adminService.getAppointmentStats());
    }

    @GetMapping("/statistics/appointments/trend")
    public Result<?> appointmentTrend() {
        return Result.ok(adminService.getAppointmentTrend());
    }

    @GetMapping("/statistics/overview")
    public Result<AdminStatisticsOverviewVO> statisticsOverview(
            @RequestParam(defaultValue = "recent") String range) {
        return Result.ok(adminStatisticsService.getOverview(range));
    }
}
