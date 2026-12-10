package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.util.List;

@Data
public class ScheduleRequest {
    @NotNull private String scheduleDate;
    @NotNull private String period;
    @NotNull private Integer maxPatients;
}
