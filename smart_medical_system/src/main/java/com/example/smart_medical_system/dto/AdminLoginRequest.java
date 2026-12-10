package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AdminLoginRequest {
    @NotBlank private String username;
    @NotBlank private String password;
}
