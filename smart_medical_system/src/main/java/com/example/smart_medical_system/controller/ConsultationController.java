package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.ChatMessageRequest;
import com.example.smart_medical_system.service.ConsultationService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
public class ConsultationController {
    private final ConsultationService consultationService;

    @GetMapping("/api/consultations")
    public Result<?> listMine(@RequestParam(required = false) String status,
                               @RequestParam(required = false) String keyword,
                               @RequestParam(required = false) Long deptId,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size) {
        return Result.ok(consultationService.listByPatient(
                AuthContext.getCurrentUserId(), status, keyword, deptId, startDate, endDate, page, size));
    }

    @GetMapping("/api/consultations/{id}/messages")
    public Result<?> getMessages(@PathVariable Long id,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "50") int size) {
        return Result.ok(consultationService.getMessages(
                id, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole(), page, size));
    }

    @PostMapping("/api/consultations/{id}/messages")
    public Result<?> sendMessage(@PathVariable Long id,
                                  @RequestBody ChatMessageRequest req) {
        return Result.ok(consultationService.sendMessage(
                id, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole(),
                req.getContent(), req.getImageUrl()));
    }

    @GetMapping("/api/consultations/by-appointment/{appointmentId}")
    public Result<?> getByAppointment(@PathVariable Long appointmentId) {
        return Result.ok(consultationService.getOrCreateByAppointmentId(
                appointmentId, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole()));
    }
}
