package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AdminDepartmentRequest;
import com.example.smart_medical_system.dto.AdminDoctorRequest;
import com.example.smart_medical_system.dto.AdminLoginRequest;
import com.example.smart_medical_system.dto.AdminMedicineRequest;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;
import com.example.smart_medical_system.dto.BatchDeleteScheduleRequest;
import com.example.smart_medical_system.service.AdminService;
import com.example.smart_medical_system.service.AdminStatisticsService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DoctorService;
import com.example.smart_medical_system.service.PrescriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final AdminStatisticsService adminStatisticsService;
    private final DoctorService doctorService;
    private final AppointmentStockService appointmentStockService;
    private final PrescriptionService prescriptionService;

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
    public Result<?> addDepartment(@Valid @RequestBody AdminDepartmentRequest req) {
        return Result.ok(adminService.addDepartment(req));
    }

    @PutMapping("/departments/{id}")
    public Result<?> updateDepartment(@PathVariable Long id, @Valid @RequestBody AdminDepartmentRequest req) {
        adminService.updateDepartment(id, req);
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
    public Result<?> addDoctor(@Valid @RequestBody AdminDoctorRequest req) {
        return Result.ok(adminService.addDoctor(req));
    }

    @PutMapping("/doctors/{id}")
    public Result<?> updateDoctor(@PathVariable Long id, @Valid @RequestBody AdminDoctorRequest req) {
        adminService.updateDoctor(id, req);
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
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) Integer status) {
        return Result.ok(adminService.listMedicines(page, size, keyword, status));
    }

    @PostMapping("/medicines")
    public Result<?> addMedicine(@Valid @RequestBody AdminMedicineRequest req) {
        return Result.ok(adminService.addMedicine(req));
    }

    @PutMapping("/medicines/{id}")
    public Result<?> updateMedicine(@PathVariable Long id, @Valid @RequestBody AdminMedicineRequest req) {
        adminService.updateMedicine(id, req);
        return Result.ok();
    }

    @PutMapping("/medicines/{id}/status")
    public Result<?> toggleMedicineStatus(@PathVariable Long id) {
        adminService.toggleMedicineStatus(id);
        return Result.ok();
    }

    @DeleteMapping("/medicines/{id}")
    public Result<?> deleteMedicine(@PathVariable Long id) {
        adminService.deleteMedicine(id);
        return Result.ok();
    }

    @GetMapping("/prescription-orders")
    public Result<?> listPrescriptionOrders(@RequestParam(required = false) String status,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(prescriptionService.listOrdersForAdmin(status, keyword, page, size));
    }

    @GetMapping("/prescription-orders/{id}")
    public Result<?> getPrescriptionOrderDetail(@PathVariable Long id) {
        return Result.ok(prescriptionService.getOrderDetailForAdmin(id));
    }

    @PutMapping("/prescription-orders/{id}/dispense")
    public Result<?> dispensePrescriptionOrder(@PathVariable Long id) {
        return Result.ok(prescriptionService.dispenseOrder(id, AuthContext.getCurrentUserId()));
    }

    @GetMapping("/schedules")
    public Result<?> listSchedules(@RequestParam(required = false) Long doctorId,
                                    @RequestParam(required = false) String doctorName,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate scheduleDate,
                                    @RequestParam(required = false) Integer status,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return Result.ok(adminService.listSchedules(doctorId, doctorName, scheduleDate, status, page, size));
    }

    @PostMapping("/schedules")
    public Result<?> addSchedule(@Valid @RequestBody AdminScheduleRequest req) {
        return Result.ok(adminService.addSchedule(req));
    }

    @GetMapping("/schedules/{id}/impact")
    public Result<?> getScheduleImpact(@PathVariable Long id) {
        return Result.ok(adminService.getScheduleImpact(id));
    }

    @PutMapping("/schedules/{id}")
    public Result<?> updateSchedule(@PathVariable Long id, @Valid @RequestBody AdminScheduleRequest req) {
        return Result.ok(adminService.updateSchedule(id, req));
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
