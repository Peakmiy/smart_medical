package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AppointmentCreateRequest {
    @NotNull private Long doctorId;
    @NotNull private Long scheduleId;
    @NotNull private String appointmentDate;
    @NotNull private String period;
    private Long patientCardId;
}
