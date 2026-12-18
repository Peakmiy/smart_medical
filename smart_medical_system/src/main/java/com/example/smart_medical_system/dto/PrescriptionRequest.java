package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PrescriptionRequest {
    private Long recordId;
    @NotNull(message = "请选择药品")
    private Long medicineId;
    private String medicineName;
    private String specification;
    private String dosage;
    private String usageMethod;
    private Integer days;
    @Min(value = 1, message = "开药数量至少为 1")
    @Max(value = 999, message = "开药数量不能超过 999")
    private Integer quantity;
    private String notes;
}
