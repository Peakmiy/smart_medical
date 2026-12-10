package com.example.smart_medical_system.dto;

import lombok.Data;
import java.util.List;

@Data
public class BatchScheduleRequest {
    private String startDate;
    private String endDate;
    private List<Integer> weekDays;
    private String period;
    private Integer maxPatients;
}
