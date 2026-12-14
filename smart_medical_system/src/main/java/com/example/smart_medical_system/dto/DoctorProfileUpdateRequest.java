package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class DoctorProfileUpdateRequest {

    @Size(max = 50, message = "医生姓名不能超过 50 个字符")
    private String name;

    @Min(value = 0, message = "性别参数无效")
    @Max(value = 2, message = "性别参数无效")
    private Integer gender;

    @Size(max = 500, message = "擅长领域不能超过 500 个字符")
    private String specialty;

    @Size(max = 2000, message = "个人简介不能超过 2000 个字符")
    private String intro;

    @Size(max = 500, message = "头像地址过长")
    private String avatar;
}
