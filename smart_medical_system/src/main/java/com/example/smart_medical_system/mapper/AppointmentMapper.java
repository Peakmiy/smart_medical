package com.example.smart_medical_system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.AppointmentSummaryStats;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DailyAppointmentStat;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentAppointmentStat;
import com.example.smart_medical_system.entity.Appointment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface AppointmentMapper extends BaseMapper<Appointment> {

    @Select("""
            SELECT
                COUNT(*) AS totalCount,
                COALESCE(SUM(CASE WHEN pay_time IS NOT NULL AND status <> 'CANCELLED' THEN 1 ELSE 0 END), 0) AS paidCount,
                COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completedCount,
                COALESCE(SUM(CASE WHEN status = 'IN_PROGRESS' THEN 1 ELSE 0 END), 0) AS inProgressCount,
                COALESCE(SUM(CASE WHEN status = 'UNPAID' THEN 1 ELSE 0 END), 0) AS unpaidCount,
                COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelledCount,
                COALESCE(SUM(CASE WHEN status = 'PAID' THEN 1 ELSE 0 END), 0) AS paidWaitingCount,
                COALESCE(SUM(CASE WHEN appointment_date = #{today} THEN 1 ELSE 0 END), 0) AS todayCount,
                COALESCE(SUM(CASE WHEN UPPER(period) = 'AM' THEN 1 ELSE 0 END), 0) AS amCount,
                COALESCE(SUM(CASE WHEN UPPER(period) = 'PM' THEN 1 ELSE 0 END), 0) AS pmCount,
                COALESCE(SUM(CASE WHEN pay_time IS NOT NULL AND status <> 'CANCELLED' AND COALESCE(refund_status, 'NONE') <> 'REFUNDED' THEN COALESCE(fee, 0) ELSE 0 END), 0) AS totalRevenue,
                COALESCE(SUM(CASE WHEN appointment_date = #{today} AND pay_time IS NOT NULL AND status <> 'CANCELLED' AND COALESCE(refund_status, 'NONE') <> 'REFUNDED' THEN COALESCE(fee, 0) ELSE 0 END), 0) AS todayRevenue,
                COALESCE(SUM(CASE WHEN refund_status = 'REFUNDED' THEN COALESCE(fee, 0) ELSE 0 END), 0) AS refundedAmount,
                COALESCE(SUM(CASE WHEN refund_status = 'REFUNDED' THEN 1 ELSE 0 END), 0) AS refundedCount
            FROM appointment
            """)
    AppointmentSummaryStats selectSummaryStats(@Param("today") LocalDate today);

    @Select("""
            SELECT
                appointment_date AS appointmentDate,
                COUNT(*) AS totalCount,
                COALESCE(SUM(CASE WHEN pay_time IS NOT NULL AND status <> 'CANCELLED' THEN 1 ELSE 0 END), 0) AS paidCount,
                COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completedCount,
                COALESCE(SUM(CASE WHEN pay_time IS NOT NULL AND status <> 'CANCELLED' AND COALESCE(refund_status, 'NONE') <> 'REFUNDED' THEN COALESCE(fee, 0) ELSE 0 END), 0) AS revenue
            FROM appointment
            WHERE appointment_date BETWEEN #{startDate} AND #{endDate}
            GROUP BY appointment_date
            ORDER BY appointment_date ASC
            """)
    List<DailyAppointmentStat> selectDailyTrend(@Param("startDate") LocalDate startDate,
                                                @Param("endDate") LocalDate endDate);

    @Select("""
            SELECT
                d.dept_id AS deptId,
                COUNT(*) AS appointmentCount,
                COALESCE(SUM(CASE WHEN a.pay_time IS NOT NULL AND a.status <> 'CANCELLED' THEN 1 ELSE 0 END), 0) AS paidCount,
                COALESCE(SUM(CASE WHEN a.pay_time IS NOT NULL AND a.status <> 'CANCELLED' AND COALESCE(a.refund_status, 'NONE') <> 'REFUNDED' THEN COALESCE(a.fee, 0) ELSE 0 END), 0) AS revenue
            FROM appointment a
            INNER JOIN doctor d ON a.doctor_id = d.id
            WHERE d.dept_id IS NOT NULL
            GROUP BY d.dept_id
            """)
    List<DepartmentAppointmentStat> selectDepartmentStats();
}
