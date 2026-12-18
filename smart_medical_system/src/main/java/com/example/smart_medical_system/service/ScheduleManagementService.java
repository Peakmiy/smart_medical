package com.example.smart_medical_system.service;

import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;

/**
 * 排班编辑、停诊联动预约与安全删除的共享领域服务（供管理端与医生端复用）。
 */
public interface ScheduleManagementService {

    /**
     * 预估排班停诊影响的预约分布；requiredDoctorId 非空时校验排班归属权。
     */
    ScheduleImpactVO getSuspendImpact(Long scheduleId, Long requiredDoctorId);

    /**
     * 编辑排班或切换停诊/恢复状态；停诊时自动取消未开诊预约并退款、清理延迟队列/缓存/Redis库存并通知医患。
     *
     * @param scheduleId                排班 ID
     * @param req                       修改内容
     * @param requiredDoctorId          医生端调用时传入当前医生 ID 强制归属校验；管理端传 null
     * @param notifyDoctorOnAdminChange 是否向医生推送管理员变更通知（管理端 true，医生端 false）
     */
    ScheduleUpdateResultVO updateSchedule(Long scheduleId,
                                          AdminScheduleRequest req,
                                          Long requiredDoctorId,
                                          boolean notifyDoctorOnAdminChange);

    /**
     * 安全删除无有效预约的排班；requiredDoctorId 非空时校验排班归属权。
     */
    void deleteSchedule(Long scheduleId, Long requiredDoctorId);
}
