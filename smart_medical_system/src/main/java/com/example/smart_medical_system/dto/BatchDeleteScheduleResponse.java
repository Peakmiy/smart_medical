package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 管理端批量删除排班响应（支持部分删除并返回跳过结果）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BatchDeleteScheduleResponse {
    private int deletedCount;
    private int skippedCount;
    private List<Long> skippedIds;
}
