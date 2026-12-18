package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 排班编辑/停诊/恢复执行结果摘要，包含停诊联动自动取消与退款统计。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleUpdateResultVO {
    private Long scheduleId;
    private Integer status;
    private int cancelledCount;
    private int refundedCount;
    private int keptCompletedCount;
}
