package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AdminDoctorRequest {

    @NotNull(message = "请选择所属科室")
    private Long deptId;

    @NotBlank(message = "登录账号不能为空")
    @Size(max = 50, message = "登录账号不能超过 50 个字符")
    private String username;

    @Size(max = 100, message = "密码长度不能超过 100 个字符")
    private String password;

    @NotBlank(message = "医生姓名不能为空")
    @Size(max = 50, message = "医生姓名不能超过 50 个字符")
    private String name;

    @Min(value = 0, message = "性别参数无效")
    @Max(value = 2, message = "性别参数无效")
    private Integer gender;

    @Size(max = 50, message = "职称不能超过 50 个字符")
    private String title;

    @DecimalMin(value = "0.00", message = "挂号费不能小于 0 元")
    @DecimalMax(value = "99999.99", message = "挂号费不能超过 99999.99 元")
    @Digits(integer = 8, fraction = 2, message = "挂号费最多保留 2 位小数")
    private BigDecimal consultationFee;

    @Size(max = 500, message = "擅长领域不能超过 500 个字符")
    private String specialty;

    private String intro;

    @Size(max = 500, message = "头像地址过长")
    private String avatar;
}
