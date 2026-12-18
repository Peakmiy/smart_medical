package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 排班停诊前的影响预估视图，供管理端与医生端二次确认弹窗展示。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleImpactVO {
    private Long scheduleId;
    private int unpaidCount;
    private int paidCount;
    private int refundableCount;
    private int inProgressCount;
    private int completedCount;
    private boolean canSuspend;
    private String blockReason;
}
