package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.common.ValidationConstants;
import com.example.smart_medical_system.enums.SmsCodeScene;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class SendCodeRequest {
    @NotBlank(message = ValidationConstants.PHONE_REQUIRED_MSG)
    @Pattern(regexp = ValidationConstants.PHONE_REGEX, message = ValidationConstants.PHONE_INVALID_MSG)
    private String phone;

    /** 验证码业务场景：REGISTER / LOGIN，默认 REGISTER 以兼容旧调用 */
    private SmsCodeScene scene = SmsCodeScene.REGISTER;
}
