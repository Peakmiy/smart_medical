package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DoctorLoginRequest {
    @NotBlank private String username;
    @NotBlank private String password;
}
