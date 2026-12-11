package com.example.smart_medical_system.dto;

import com.example.smart_medical_system.entity.Schedule;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 管理端排班列表视图对象，包含医生姓名和所属科室名称。
 */
@Data
public class AdminScheduleVO {
    private Long id;
    private Long doctorId;
    private String doctorName;
    private String deptName;
    private LocalDate scheduleDate;
    private String period;
    private Integer maxPatients;
    private Integer reservedCount;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static AdminScheduleVO from(Schedule schedule, String doctorName, String deptName) {
        AdminScheduleVO vo = new AdminScheduleVO();
        vo.setId(schedule.getId());
        vo.setDoctorId(schedule.getDoctorId());
        vo.setDoctorName(doctorName);
        vo.setDeptName(deptName);
        vo.setScheduleDate(schedule.getScheduleDate());
        vo.setPeriod(schedule.getPeriod());
        vo.setMaxPatients(schedule.getMaxPatients());
        vo.setReservedCount(schedule.getReservedCount());
        vo.setStatus(schedule.getStatus());
        vo.setCreateTime(schedule.getCreateTime());
        vo.setUpdateTime(schedule.getUpdateTime());
        return vo;
    }
}
