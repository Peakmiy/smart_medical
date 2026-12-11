package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginByCodeRequest {
    @NotBlank(message = "请输入手机号")
    private String phone;

    @NotBlank(message = "请输入验证码")
    private String code;
}
