package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 医生端编辑/停诊/恢复本人排班请求体（仅白名单字段，不包含 doctorId 与 reservedCount）。
 */
@Data
public class DoctorScheduleUpdateRequest {

    private LocalDate scheduleDate;

    private String period;

    @Min(value = 1, message = "最大接诊人数需在 1~500 之间")
    @Max(value = 500, message = "最大接诊人数需在 1~500 之间")
    private Integer maxPatients;

    @Min(value = 0, message = "排班状态无效")
    @Max(value = 1, message = "排班状态无效")
    private Integer status;

    @Size(max = 180, message = "停诊原因不能超过 180 个字符")
    private String suspendReason;
}
