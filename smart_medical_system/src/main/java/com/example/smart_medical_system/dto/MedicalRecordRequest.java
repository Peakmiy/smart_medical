package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MedicalRecordRequest {
    @NotNull private Long appointmentId;
    private String chiefComplaint;
    private String presentIllness;
    private String pastHistory;
    private String diagnosis;
    private String advice;
}
