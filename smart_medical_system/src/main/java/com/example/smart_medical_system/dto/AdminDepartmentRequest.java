package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminDepartmentRequest {

    @NotBlank(message = "科室名称不能为空")
    @Size(max = 100, message = "科室名称不能超过 100 个字符")
    private String name;

    @Size(max = 500, message = "科室简介不能超过 500 个字符")
    private String description;

    @Min(value = 0, message = "排序号不能为负数")
    private Integer sortOrder;
}
