package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AiTriageRequest {
    @NotBlank(message = "Symptoms description is required")
    private String symptoms;

    /** 会话ID（nullable：不传时自动创建新会话） */
    private Long sessionId;
}