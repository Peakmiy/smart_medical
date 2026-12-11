package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 管理端批量删除排班请求。
 */
@Data
public class BatchDeleteScheduleRequest {
    @NotEmpty(message = "请选择要删除的排班")
    private List<Long> ids;
}
