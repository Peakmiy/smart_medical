package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.service.AppointmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AppointmentController {
    private final AppointmentService appointmentService;

    @PostMapping("/api/appointments")
    public Result<?> create(Authentication auth, @Valid @RequestBody AppointmentCreateRequest req) {
        return Result.ok(appointmentService.create((Long) auth.getPrincipal(), req));
    }

    @GetMapping("/api/appointments")
    public Result<?> listMine(Authentication auth,
                               @RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "3") int size) {
        return Result.ok(appointmentService.listByPatientWithDetail((Long) auth.getPrincipal(), status, page, size));
    }

    @GetMapping("/api/appointments/{id}")
    public Result<?> getById(@PathVariable Long id) {
        return Result.ok(appointmentService.getById(id));
    }

    @PutMapping("/api/appointments/{id}/pay")
    public Result<?> pay(@PathVariable Long id, Authentication auth) {
        appointmentService.pay(id, (Long) auth.getPrincipal());
        return Result.ok();
    }

    @PutMapping("/api/appointments/{id}/cancel")
    public Result<?> cancel(@PathVariable Long id, Authentication auth) {
        appointmentService.cancel(id, (Long) auth.getPrincipal());
        return Result.ok();
    }
}
