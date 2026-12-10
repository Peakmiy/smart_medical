package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RegisterRequest {
    @NotBlank @Pattern(regexp = "^1([38][0-9]|4[579]|5[0-3,5-9]|6[6]|7[0135678]|9[89])\\d{8}$", message = "电话号码无效！")
    private String phone;
    @NotBlank @Pattern(regexp = "^[a-zA-Z\\d]{6}$", message = "验证码错误！")
    private String code;
    @NotBlank(message = "请输入密码！")
    private String password;
}
