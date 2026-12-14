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
    @NotBlank(message = ValidationConstants.VERIFY_CODE_REQUIRED_MSG)
    @Pattern(regexp = ValidationConstants.VERIFY_CODE_REGEX, message = ValidationConstants.VERIFY_CODE_INVALID_MSG)
    private String code;
    @NotBlank(message = "请输入密码！")
    private String password;
}
