package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.*;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/doctor")
@RequiredArgsConstructor
public class DoctorController {
    private final DoctorService doctorService;
    private final AppointmentService appointmentService;
    private final ConsultationService consultationService;
    private final MedicalRecordService medicalRecordService;
    private final PrescriptionService prescriptionService;
    private final MedicineMapper medicineMapper;

    @PostMapping("/login")
    public Result<?> login(@Valid @RequestBody DoctorLoginRequest req) {
        return Result.ok(doctorService.login(req));
    }

    @GetMapping("/profile")
    public Result<?> getProfile() {
        return Result.ok(doctorService.getProfile(AuthContext.getCurrentUserId()));
    }

    @PutMapping("/profile")
    public Result<?> updateProfile(@Valid @RequestBody DoctorProfileUpdateRequest req) {
        doctorService.updateProfile(AuthContext.getCurrentUserId(), req);
        return Result.ok();
    }

    @PutMapping("/password")
    public Result<?> changePassword(@Valid @RequestBody PasswordChangeRequest req) {
        doctorService.changePassword(AuthContext.getCurrentUserId(), req);
        return Result.ok();
    }

    @GetMapping("/schedules")
    public Result<?> getSchedules(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate scheduleDate,
                                  @RequestParam(required = false) Integer status,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "10") int size) {
        return Result.ok(doctorService.listSchedules(AuthContext.getCurrentUserId(), scheduleDate, status, page, size));
    }

    @PostMapping("/schedules")
    public Result<?> addSchedule(@RequestBody ScheduleRequest req) {
        return Result.ok(doctorService.addSchedule(AuthContext.getCurrentUserId(), req));
    }

    @PostMapping("/schedules/batch")
    public Result<?> batchSchedule(@RequestBody BatchScheduleRequest req) {
        doctorService.batchSchedule(AuthContext.getCurrentUserId(), req);
        return Result.ok();
    }

    @GetMapping("/schedules/{id}/impact")
    public Result<?> getScheduleImpact(@PathVariable Long id) {
        return Result.ok(doctorService.getScheduleImpact(AuthContext.getCurrentUserId(), id));
    }

    @PutMapping("/schedules/{id}")
    public Result<?> updateSchedule(@PathVariable Long id, @Valid @RequestBody DoctorScheduleUpdateRequest req) {
        return Result.ok(doctorService.updateSchedule(AuthContext.getCurrentUserId(), id, req));
    }

    @DeleteMapping("/schedules/{id}")
    public Result<?> deleteSchedule(@PathVariable Long id) {
        doctorService.deleteSchedule(AuthContext.getCurrentUserId(), id);
        return Result.ok();
    }

    @GetMapping("/appointments")
    public Result<?> listAppointments(@RequestParam(required = false) String status,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate appointmentDate,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return Result.ok(appointmentService.listByDoctor(
                AuthContext.getCurrentUserId(), status, appointmentDate, page, size));
    }

    @GetMapping("/statistics/appointments/trend")
    public Result<?> appointmentTrend() {
        return Result.ok(doctorService.getAppointmentTrend(AuthContext.getCurrentUserId()));
    }

    @PutMapping("/appointments/{id}/confirm")
    public Result<?> confirmAppointment(@PathVariable Long id) {
        appointmentService.confirmAppointment(id, AuthContext.getCurrentUserId());
        return Result.ok();
    }

    @GetMapping("/consultations")
    public Result<?> listConsultations(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate appointmentDate,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return Result.ok(consultationService.listByDoctor(
                AuthContext.getCurrentUserId(), appointmentDate, page, size));
    }

    @PutMapping("/consultations/{id}/finish")
    public Result<?> finishConsultation(@PathVariable Long id) {
        consultationService.finishConsultation(id, AuthContext.getCurrentUserId());
        return Result.ok();
    }

    @PostMapping("/medical-records")
    public Result<?> createMedicalRecord(@RequestBody MedicalRecordRequest req) {
        return Result.ok(medicalRecordService.create(AuthContext.getCurrentUserId(), req));
    }

    @PutMapping("/medical-records/{id}")
    public Result<?> updateMedicalRecord(@PathVariable Long id,
                                          @RequestBody MedicalRecordRequest req) {
        medicalRecordService.update(id, AuthContext.getCurrentUserId(), req);
        return Result.ok();
    }

    @GetMapping("/medical-records/{appointmentId}")
    public Result<?> getMedicalRecord(@PathVariable Long appointmentId) {
        return Result.ok(medicalRecordService.getByAppointmentId(
                appointmentId, AuthContext.getCurrentUserId(), AuthContext.ROLE_DOCTOR));
    }

    @PostMapping("/prescriptions")
    public Result<?> createPrescription(@Valid @RequestBody PrescriptionRequest req) {
        return Result.ok(prescriptionService.create(AuthContext.getCurrentUserId(), req));
    }

    @PutMapping("/prescriptions/{id}")
    public Result<?> updatePrescription(@PathVariable Long id, @Valid @RequestBody PrescriptionRequest req) {
        return Result.ok(prescriptionService.update(id, AuthContext.getCurrentUserId(), req));
    }

    @DeleteMapping("/prescriptions/{id}")
    public Result<?> deletePrescription(@PathVariable Long id) {
        prescriptionService.delete(id, AuthContext.getCurrentUserId());
        return Result.ok();
    }

    @GetMapping("/prescriptions/{recordId}")
    public Result<?> getPrescriptions(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.getByRecordId(
                recordId, AuthContext.getCurrentUserId(), AuthContext.ROLE_DOCTOR));
    }

    @GetMapping("/prescriptions/{recordId}/order")
    public Result<?> getPrescriptionOrder(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.getOrderByRecordId(
                recordId, AuthContext.getCurrentUserId(), AuthContext.ROLE_DOCTOR));
    }

    @GetMapping("/medicines")
    public Result<?> listMedicines(@RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "100") int size,
                                    @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<Medicine> qw = new LambdaQueryWrapper<Medicine>()
                .eq(Medicine::getStatus, 1)
                .orderByAsc(Medicine::getId);
        if (keyword != null && !keyword.isBlank()) {
            qw.like(Medicine::getName, keyword.trim());
        }
        return Result.ok(medicineMapper.selectPage(new Page<>(page, size), qw));
    }
}
