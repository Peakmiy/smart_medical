package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.common.ValidationConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResetPasswordRequest {
    @NotBlank(message = ValidationConstants.PHONE_REQUIRED_MSG)
    @Pattern(regexp = ValidationConstants.PHONE_REGEX, message = ValidationConstants.PHONE_INVALID_MSG)
    private String phone;

    @NotBlank(message = ValidationConstants.VERIFY_CODE_REQUIRED_MSG)
    @Pattern(regexp = ValidationConstants.VERIFY_CODE_REGEX, message = ValidationConstants.VERIFY_CODE_INVALID_MSG)
    private String code;

    @NotBlank(message = "请输入新密码")
    @Size(min = 6, message = "新密码长度不能少于 6 位")
    private String newPassword;
}
