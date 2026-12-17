package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 统计看板 SQL 聚合查询结果投影模型（避免全表拉取实体到内存）。
 */
public final class StatisticsAggregationDTO {

    private StatisticsAggregationDTO() {
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppointmentSummaryStats {
        private long totalCount;
        private long paidCount;
        private long completedCount;
        private long inProgressCount;
        private long unpaidCount;
        private long cancelledCount;
        private long paidWaitingCount;
        private long todayCount;
        private long amCount;
        private long pmCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyAppointmentStat {
        private LocalDate appointmentDate;
        private int totalCount;
        private int paidCount;
        private int completedCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentAppointmentStat {
        private Long deptId;
        private long appointmentCount;
        private long paidCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentScheduleLoadStat {
        private Long deptId;
        private int totalCapacity;
        private int totalReserved;
    }
}
