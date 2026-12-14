package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PatientProfileUpdateRequest {

    @Size(max = 50, message = "真实姓名不能超过 50 个字符")
    private String name;

    @Min(value = 0, message = "性别参数无效")
    @Max(value = 2, message = "性别参数无效")
    private Integer gender;

    @Min(value = 0, message = "年龄不能小于 0")
    @Max(value = 150, message = "年龄不能大于 150")
    private Integer age;

    @Pattern(
            regexp = "^$|^[1-9]\\d{5}(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[0-9Xx]$",
            message = "身份证号格式不正确"
    )
    private String idCard;

    @Size(max = 500, message = "头像地址过长")
    private String avatar;
}
