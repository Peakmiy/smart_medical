package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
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
        private BigDecimal totalRevenue;
        private BigDecimal todayRevenue;
        private BigDecimal refundedAmount;
        private long refundedCount;

        public AppointmentSummaryStats(long totalCount, long paidCount, long completedCount, long inProgressCount,
                                       long unpaidCount, long cancelledCount, long paidWaitingCount, long todayCount,
                                       long amCount, long pmCount) {
            this(totalCount, paidCount, completedCount, inProgressCount, unpaidCount, cancelledCount,
                    paidWaitingCount, todayCount, amCount, pmCount,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0L);
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyAppointmentStat {
        private LocalDate appointmentDate;
        private int totalCount;
        private int paidCount;
        private int completedCount;
        private BigDecimal revenue;

        public DailyAppointmentStat(LocalDate appointmentDate, int totalCount, int paidCount, int completedCount) {
            this(appointmentDate, totalCount, paidCount, completedCount, BigDecimal.ZERO);
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentAppointmentStat {
        private Long deptId;
        private long appointmentCount;
        private long paidCount;
        private BigDecimal revenue;

        public DepartmentAppointmentStat(Long deptId, long appointmentCount, long paidCount) {
            this(deptId, appointmentCount, paidCount, BigDecimal.ZERO);
        }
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
