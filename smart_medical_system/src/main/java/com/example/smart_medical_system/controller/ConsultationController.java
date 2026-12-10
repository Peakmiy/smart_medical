package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.ChatMessageRequest;
import com.example.smart_medical_system.service.ConsultationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class ConsultationController {
    private final ConsultationService consultationService;

    @GetMapping("/api/consultations")
    public Result<?> listMine(Authentication auth,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size) {
        return Result.ok(consultationService.listByPatient((Long) auth.getPrincipal(), page, size));
    }

    @GetMapping("/api/consultations/{id}/messages")
    public Result<?> getMessages(@PathVariable Long id,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "50") int size) {
        return Result.ok(consultationService.getMessages(id, page, size));
    }

    @PostMapping("/api/consultations/{id}/messages")
    public Result<?> sendMessage(@PathVariable Long id, Authentication auth,
                                  @RequestBody ChatMessageRequest req) {
        String role = auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", "");
        return Result.ok(consultationService.sendMessage(id, (Long) auth.getPrincipal(), role, req.getContent()));
    }

    @GetMapping("/api/consultations/by-appointment/{appointmentId}")
    public Result<?> getByAppointment(@PathVariable Long appointmentId) {
        return Result.ok(consultationService.getOrCreateByAppointmentId(appointmentId));
    }
}
