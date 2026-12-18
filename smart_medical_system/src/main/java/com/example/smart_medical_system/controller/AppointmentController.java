package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AppointmentConfigVO;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentPayRequest;
import com.example.smart_medical_system.service.AppointmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
public class AppointmentController {
    private final AppointmentService appointmentService;

    @GetMapping("/api/appointments/config")
    public Result<AppointmentConfigVO> getConfig() {
        return Result.ok(appointmentService.getConfig());
    }

    @PostMapping("/api/appointments")
    public Result<?> create(@Valid @RequestBody AppointmentCreateRequest req) {
        return Result.ok(appointmentService.create(AuthContext.getCurrentUserId(), req));
    }

    @GetMapping("/api/appointments")
    public Result<?> listMine(@RequestParam(required = false) String status,
                               @RequestParam(required = false) String doctorName,
                               @RequestParam(required = false) Long deptId,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "3") int size) {
        return Result.ok(appointmentService.listByPatientWithDetail(
                AuthContext.getCurrentUserId(), status, doctorName, deptId, startDate, endDate, page, size));
    }

    @GetMapping("/api/appointments/{id}")
    public Result<?> getById(@PathVariable Long id) {
        return Result.ok(appointmentService.getDetailById(
                id, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole()));
    }

    @PutMapping("/api/appointments/{id}/pay")
    public Result<?> pay(@PathVariable Long id,
                         @RequestBody(required = false) AppointmentPayRequest req) {
        String payMethod = req == null ? null : req.getPayMethod();
        return Result.ok(appointmentService.pay(id, AuthContext.getCurrentUserId(), payMethod));
    }

    @PutMapping("/api/appointments/{id}/cancel")
    public Result<?> cancel(@PathVariable Long id) {
        appointmentService.cancel(id, AuthContext.getCurrentUserId());
        return Result.ok();
    }
}
