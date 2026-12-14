package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.common.ValidationConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RegisterRequest {
    @NotBlank(message = ValidationConstants.PHONE_REQUIRED_MSG)
    @Pattern(regexp = ValidationConstants.PHONE_REGEX, message = ValidationConstants.PHONE_INVALID_MSG)
    private String phone;
    @NotBlank @Pattern(regexp = "^[a-zA-Z\\d]{6}$", message = "验证码错误！")
    private String code;
    @NotBlank(message = "请输入密码！")
    private String password;
}
