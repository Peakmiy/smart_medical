package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.*;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;

@RestController
@RequestMapping("/api/doctor")
@RequiredArgsConstructor
public class DoctorController {
    private final DoctorService doctorService;
    private final AppointmentService appointmentService;
    private final ConsultationService consultationService;
    private final MedicalRecordService medicalRecordService;
    private final PrescriptionService prescriptionService;
    private final ScheduleMapper scheduleMapper;
    private final MedicineMapper medicineMapper;

    @PostMapping("/login")
    public Result<?> login(@Valid @RequestBody DoctorLoginRequest req) {
        return Result.ok(doctorService.login(req));
    }

    @GetMapping("/profile")
    public Result<?> getProfile(Authentication auth) {
        return Result.ok(doctorService.getProfile((Long) auth.getPrincipal()));
    }

    @PutMapping("/profile")
    public Result<?> updateProfile(Authentication auth, @RequestBody Doctor update) {
        doctorService.updateProfile((Long) auth.getPrincipal(), update);
        return Result.ok();
    }

    @PutMapping("/password")
    public Result<?> changePassword(Authentication auth, @RequestBody PasswordChangeRequest req) {
        doctorService.changePassword((Long) auth.getPrincipal(), req);
        return Result.ok();
    }

    @GetMapping("/schedules")
    public Result<?> getSchedules(Authentication auth,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "10") int size) {
        return Result.ok(scheduleMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Schedule>()
                        .eq(Schedule::getDoctorId, auth.getPrincipal())
                        .orderByAsc(Schedule::getScheduleDate)));
    }

    @PostMapping("/schedules")
    public Result<?> addSchedule(Authentication auth, @RequestBody ScheduleRequest req) {
        return Result.ok(doctorService.addSchedule((Long) auth.getPrincipal(), req));
    }

    @PostMapping("/schedules/batch")
    public Result<?> batchSchedule(Authentication auth, @RequestBody BatchScheduleRequest req) {
        doctorService.batchSchedule((Long) auth.getPrincipal(), req);
        return Result.ok();
    }

    @GetMapping("/appointments")
    public Result<?> listAppointments(Authentication auth,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return Result.ok(appointmentService.listByDoctor((Long) auth.getPrincipal(), status, page, size));
    }

    @GetMapping("/statistics/appointments/trend")
    public Result<?> appointmentTrend(Authentication auth) {
        return Result.ok(doctorService.getAppointmentTrend((Long) auth.getPrincipal()));
    }

    @PutMapping("/appointments/{id}/confirm")
    public Result<?> confirmAppointment(@PathVariable Long id, Authentication auth) {
        appointmentService.confirmAppointment(id, (Long) auth.getPrincipal());
        return Result.ok();
    }

    @GetMapping("/consultations")
    public Result<?> listConsultations(Authentication auth,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return Result.ok(consultationService.listByDoctor((Long) auth.getPrincipal(), page, size));
    }

    @PutMapping("/consultations/{id}/finish")
    public Result<?> finishConsultation(@PathVariable Long id, Authentication auth) {
        consultationService.finishConsultation(id, (Long) auth.getPrincipal());
        return Result.ok();
    }

    @PostMapping("/medical-records")
    public Result<?> createMedicalRecord(Authentication auth, @RequestBody MedicalRecordRequest req) {
        return Result.ok(medicalRecordService.create((Long) auth.getPrincipal(), req));
    }

    @PutMapping("/medical-records/{id}")
    public Result<?> updateMedicalRecord(@PathVariable Long id, Authentication auth,
                                          @RequestBody MedicalRecordRequest req) {
        medicalRecordService.update(id, (Long) auth.getPrincipal(), req);
        return Result.ok();
    }

    @GetMapping("/medical-records/{appointmentId}")
    public Result<?> getMedicalRecord(@PathVariable Long appointmentId) {
        return Result.ok(medicalRecordService.getByAppointmentId(appointmentId));
    }

    @PostMapping("/prescriptions")
    public Result<?> createPrescription(@RequestBody PrescriptionRequest req) {
        return Result.ok(prescriptionService.create(req));
    }

    @GetMapping("/prescriptions/{recordId}")
    public Result<?> getPrescriptions(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.getByRecordId(recordId));
    }

    @GetMapping("/medicines")
    public Result<?> listMedicines(@RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "100") int size,
                                    @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<Medicine> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            qw.like(Medicine::getName, keyword);
        }
        return Result.ok(medicineMapper.selectPage(new Page<>(page, size), qw));
    }
}
