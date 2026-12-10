package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PrescriptionRequest {
    @NotNull private Long recordId;
    @NotNull private Long medicineId;
    private String medicineName;
    private String specification;
    private String dosage;
    private String usageMethod;
    private Integer days;
    private String notes;
}
