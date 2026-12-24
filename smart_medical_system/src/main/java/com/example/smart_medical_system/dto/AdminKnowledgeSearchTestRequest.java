package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AdminKnowledgeSearchTestRequest {
    @NotBlank(message = "检索问题不能为空")
    private String query;

    private String category;

    @Min(value = 1, message = "topK 最小为 1")
    @Max(value = 12, message = "topK 最大为 12")
    private Integer topK = 4;

    @DecimalMin(value = "0.0", message = "minScore 范围为 0~1")
    @DecimalMax(value = "1.0", message = "minScore 范围为 0~1")
    private Double minScore = 0.35;
}
