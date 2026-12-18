package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminStatisticsOverviewVO {
    private String range;
    private Summary summary;
    private List<TrendPoint> trend;
    private List<StatusItem> statusDistribution;
    private List<DepartmentStatItem> departmentStats;
    private List<PeriodItem> periodDistribution;
    private List<TitleItem> titleDistribution;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Summary {
        private long totalAppointments;
        private long paidAppointments;
        private long completedAppointments;
        private long inProgressAppointments;
        private long unpaidAppointments;
        private long cancelledAppointments;
        private long todayAppointments;
        private double paymentRate;
        private double completionRate;
        private long departmentCount;
        private long activeDoctorCount;
        private long totalDoctorCount;
        private long patientCount;
        private long medicineCount;
        private long consultationCount;
        private long completedConsultationCount;
        private long aiDiagnosisCount;
        private long upcomingCapacity;
        private long upcomingReserved;
        private double upcomingUtilizationRate;
        private BigDecimal totalRevenue;
        private BigDecimal todayRevenue;
        private BigDecimal refundedAmount;
        private long refundedAppointments;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrendPoint {
        private String date;
        private String label;
        private int total;
        private int paid;
        private int completed;
        private BigDecimal revenue;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatusItem {
        private String status;
        private String label;
        private long count;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentStatItem {
        private Long deptId;
        private String deptName;
        private int doctorCount;
        private long appointmentCount;
        private long paidCount;
        private BigDecimal revenue;
        private int upcomingCapacity;
        private int upcomingReserved;
        private double utilizationRate;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PeriodItem {
        private String period;
        private String label;
        private long count;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TitleItem {
        private String title;
        private long count;
    }
}
