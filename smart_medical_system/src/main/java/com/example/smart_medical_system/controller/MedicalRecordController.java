package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.PrescriptionPayRequest;
import com.example.smart_medical_system.service.MedicalRecordService;
import com.example.smart_medical_system.service.PrescriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class MedicalRecordController {
    private final MedicalRecordService medicalRecordService;
    private final PrescriptionService prescriptionService;

    @GetMapping("/api/medical-records/{appointmentId}")
    public Result<?> getByAppointment(@PathVariable Long appointmentId) {
        return Result.ok(medicalRecordService.getByAppointmentId(
                appointmentId, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole()));
    }

    @GetMapping("/api/prescriptions/{recordId}")
    public Result<?> getPrescriptions(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.getByRecordId(
                recordId, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole()));
    }

    @GetMapping("/api/prescriptions/{recordId}/order")
    public Result<?> getPrescriptionOrder(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.getOrderByRecordId(
                recordId, AuthContext.getCurrentUserId(), AuthContext.getCurrentRole()));
    }

    @PutMapping("/api/prescriptions/{recordId}/pay")
    public Result<?> payPrescriptionOrder(@PathVariable Long recordId,
                                          @RequestBody(required = false) PrescriptionPayRequest req) {
        String payMethod = req == null ? null : req.getPayMethod();
        return Result.ok(prescriptionService.payOrder(recordId, AuthContext.getCurrentUserId(), payMethod));
    }

    @PutMapping("/api/prescriptions/{recordId}/refund")
    public Result<?> refundPrescriptionOrder(@PathVariable Long recordId) {
        return Result.ok(prescriptionService.refundOrder(recordId, AuthContext.getCurrentUserId()));
    }
}
