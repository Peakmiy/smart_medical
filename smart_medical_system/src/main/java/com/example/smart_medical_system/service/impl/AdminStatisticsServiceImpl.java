package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.DepartmentStatItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.PeriodItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.StatusItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.Summary;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.TitleItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.TrendPoint;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.AppointmentSummaryStats;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DailyAppointmentStat;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentAppointmentStat;
import com.example.smart_medical_system.dto.StatisticsAggregationDTO.DepartmentScheduleLoadStat;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.ConsultationStatus;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.mapper.AiDiagnosisMapper;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DepartmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AdminStatisticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminStatisticsServiceImpl implements AdminStatisticsService {

    private static final DateTimeFormatter SHORT_DATE_FMT = DateTimeFormatter.ofPattern("MM-dd");
    private static final String[] WEEKDAY_LABELS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;
    private final PatientMapper patientMapper;
    private final MedicineMapper medicineMapper;
    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final ConsultationMapper consultationMapper;
    private final AiDiagnosisMapper aiDiagnosisMapper;

    @Override
    public AdminStatisticsOverviewVO getOverview(String range) {
        String normalizedRange = normalizeRange(range);
        LocalDate today = LocalDate.now();
        LocalDate upcomingEnd = today.plusDays(6);

        LocalDate trendStart;
        LocalDate trendEnd;
        if ("past7".equals(normalizedRange)) {
            trendStart = today.minusDays(6);
            trendEnd = today;
        } else if ("week".equals(normalizedRange)) {
            trendStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            trendEnd = trendStart.plusDays(6);
        } else {
            // recent: 过去 6 天 + 今天 + 未来 7 天（共 14 天），同时反映历史就诊与未来预约热度
            trendStart = today.minusDays(6);
            trendEnd = today.plusDays(7);
        }

        List<Department> departments = safeList(departmentMapper.selectList(
                new LambdaQueryWrapper<Department>().orderByAsc(Department::getSortOrder, Department::getId)));
        List<Doctor> doctors = safeList(doctorMapper.selectList(null));

        // 预约与排班维度均在数据库端 GROUP BY / SUM 聚合，避免全表拉取到 JVM 内存
        AppointmentSummaryStats apptSummary = appointmentMapper.selectSummaryStats(today);
        if (apptSummary == null) {
            apptSummary = new AppointmentSummaryStats();
        }
        List<DailyAppointmentStat> dailyTrendRows = safeList(appointmentMapper.selectDailyTrend(trendStart, trendEnd));
        List<DepartmentAppointmentStat> deptApptRows = safeList(appointmentMapper.selectDepartmentStats());
        List<DepartmentScheduleLoadStat> upcomingLoadRows = safeList(
                scheduleMapper.selectUpcomingLoadByDepartment(today, upcomingEnd));

        long patientCount = safeCount(patientMapper.selectCount(null));
        long medicineCount = safeCount(medicineMapper.selectCount(null));
        long consultationCount = safeCount(consultationMapper.selectCount(null));
        long completedConsultationCount = safeCount(consultationMapper.selectCount(
                new LambdaQueryWrapper<Consultation>().eq(Consultation::getStatus, ConsultationStatus.COMPLETED.getCode())));
        long aiDiagnosisCount = safeCount(aiDiagnosisMapper.selectCount(null));

        // 1. 医生与科室映射、职称统计
        Map<Long, Integer> deptActiveDoctorCount = new HashMap<>();
        Map<String, Long> titleCounts = new LinkedHashMap<>();
        long activeDoctorCount = 0;

        for (Doctor doc : doctors) {
            if (Integer.valueOf(1).equals(doc.getStatus())) {
                activeDoctorCount++;
                if (doc.getDeptId() != null) {
                    deptActiveDoctorCount.merge(doc.getDeptId(), 1, Integer::sum);
                }
                String title = (doc.getTitle() == null || doc.getTitle().isBlank()) ? "其他医师" : doc.getTitle().trim();
                titleCounts.merge(title, 1L, Long::sum);
            }
        }

        // 2. 预约汇总与按日趋势补齐零值日期桶
        long totalAppointments = apptSummary.getTotalCount();
        long paidAppointments = apptSummary.getPaidCount();
        long completedAppointments = apptSummary.getCompletedCount();
        long inProgressAppointments = apptSummary.getInProgressCount();
        long unpaidAppointments = apptSummary.getUnpaidCount();
        long cancelledAppointments = apptSummary.getCancelledCount();
        long paidWaitingCount = apptSummary.getPaidWaitingCount();
        long todayAppointments = apptSummary.getTodayCount();
        long amCount = apptSummary.getAmCount();
        long pmCount = apptSummary.getPmCount();

        Map<LocalDate, DailyAppointmentStat> dailyStatMap = new HashMap<>(dailyTrendRows.size());
        for (DailyAppointmentStat row : dailyTrendRows) {
            if (row != null && row.getAppointmentDate() != null) {
                dailyStatMap.put(row.getAppointmentDate(), row);
            }
        }

        List<TrendPoint> trend = new ArrayList<>();
        int idx = 0;
        for (LocalDate date = trendStart; !date.isAfter(trendEnd); date = date.plusDays(1)) {
            DailyAppointmentStat stat = dailyStatMap.get(date);
            int total = stat == null ? 0 : stat.getTotalCount();
            int paid = stat == null ? 0 : stat.getPaidCount();
            int completed = stat == null ? 0 : stat.getCompletedCount();
            BigDecimal revenue = safeAmount(stat == null ? null : stat.getRevenue());
            String label = "week".equals(normalizedRange)
                    ? WEEKDAY_LABELS[idx] + " (" + date.format(SHORT_DATE_FMT) + ")"
                    : date.format(SHORT_DATE_FMT);
            trend.add(new TrendPoint(date.toString(), label, total, paid, completed, revenue));
            idx++;
        }

        // 3. 按科室聚合预约量、挂号净营收与未来 7 天排班负载
        Map<Long, Long> deptApptCount = new HashMap<>(deptApptRows.size());
        Map<Long, Long> deptPaidCount = new HashMap<>(deptApptRows.size());
        Map<Long, BigDecimal> deptRevenueMap = new HashMap<>(deptApptRows.size());
        for (DepartmentAppointmentStat row : deptApptRows) {
            if (row != null && row.getDeptId() != null) {
                deptApptCount.put(row.getDeptId(), row.getAppointmentCount());
                deptPaidCount.put(row.getDeptId(), row.getPaidCount());
                deptRevenueMap.put(row.getDeptId(), safeAmount(row.getRevenue()));
            }
        }

        Map<Long, Integer> deptUpcomingCapacity = new HashMap<>(upcomingLoadRows.size());
        Map<Long, Integer> deptUpcomingReserved = new HashMap<>(upcomingLoadRows.size());
        long totalUpcomingCapacity = 0;
        long totalUpcomingReserved = 0;

        for (DepartmentScheduleLoadStat row : upcomingLoadRows) {
            if (row == null) {
                continue;
            }
            int cap = Math.max(0, row.getTotalCapacity());
            int res = Math.max(0, row.getTotalReserved());
            totalUpcomingCapacity += cap;
            totalUpcomingReserved += res;
            if (row.getDeptId() != null) {
                deptUpcomingCapacity.merge(row.getDeptId(), cap, Integer::sum);
                deptUpcomingReserved.merge(row.getDeptId(), res, Integer::sum);
            }
        }

        // 4. 组装状态分布
        List<StatusItem> statusDistribution = List.of(
                new StatusItem(AppointmentStatus.COMPLETED.getCode(), "已完成", completedAppointments),
                new StatusItem(AppointmentStatus.PAID.getCode(), "已支付待诊", paidWaitingCount),
                new StatusItem(AppointmentStatus.IN_PROGRESS.getCode(), "就诊中", inProgressAppointments),
                new StatusItem(AppointmentStatus.UNPAID.getCode(), "待支付", unpaidAppointments),
                new StatusItem(AppointmentStatus.CANCELLED.getCode(), "已取消", cancelledAppointments)
        );

        // 5. 组装各科室统计（按预约量、未来已约、医生数降序）
        List<DepartmentStatItem> departmentStats = new ArrayList<>(departments.size());
        for (Department dept : departments) {
            Long deptId = dept.getId();
            int docCnt = deptActiveDoctorCount.getOrDefault(deptId, 0);
            long apptCnt = deptApptCount.getOrDefault(deptId, 0L);
            long paidCnt = deptPaidCount.getOrDefault(deptId, 0L);
            BigDecimal deptRev = deptRevenueMap.getOrDefault(deptId, safeAmount(null));
            int upCap = deptUpcomingCapacity.getOrDefault(deptId, 0);
            int upRes = deptUpcomingReserved.getOrDefault(deptId, 0);
            departmentStats.add(new DepartmentStatItem(
                    deptId,
                    dept.getName(),
                    docCnt,
                    apptCnt,
                    paidCnt,
                    deptRev,
                    upCap,
                    upRes,
                    calcRate(upRes, upCap)
            ));
        }
        departmentStats.sort(Comparator
                .comparingLong(DepartmentStatItem::getAppointmentCount).reversed()
                .thenComparingInt(DepartmentStatItem::getUpcomingReserved).reversed()
                .thenComparingInt(DepartmentStatItem::getDoctorCount).reversed());

        // 6. 时段分布与职称分布
        List<PeriodItem> periodDistribution = List.of(
                new PeriodItem(PeriodEnum.AM.getCode(), "上午门诊", amCount),
                new PeriodItem(PeriodEnum.PM.getCode(), "下午门诊", pmCount)
        );

        List<TitleItem> titleDistribution = titleCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(e -> new TitleItem(e.getKey(), e.getValue()))
                .toList();

        Summary summary = new Summary(
                totalAppointments,
                paidAppointments,
                completedAppointments,
                inProgressAppointments,
                unpaidAppointments,
                cancelledAppointments,
                todayAppointments,
                calcRate(paidAppointments, totalAppointments),
                calcRate(completedAppointments, paidAppointments),
                departments.size(),
                activeDoctorCount,
                doctors.size(),
                patientCount,
                medicineCount,
                consultationCount,
                completedConsultationCount,
                aiDiagnosisCount,
                totalUpcomingCapacity,
                totalUpcomingReserved,
                calcRate(totalUpcomingReserved, totalUpcomingCapacity),
                safeAmount(apptSummary.getTotalRevenue()),
                safeAmount(apptSummary.getTodayRevenue()),
                safeAmount(apptSummary.getRefundedAmount()),
                apptSummary.getRefundedCount()
        );

        return new AdminStatisticsOverviewVO(
                normalizedRange,
                summary,
                trend,
                statusDistribution,
                departmentStats,
                periodDistribution,
                titleDistribution
        );
    }

    private String normalizeRange(String range) {
        if ("past7".equalsIgnoreCase(range)) {
            return "past7";
        }
        if ("week".equalsIgnoreCase(range)) {
            return "week";
        }
        return "recent";
    }

    private double calcRate(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return Math.round((numerator * 1000.0) / denominator) / 10.0;
    }

    private long safeCount(Long count) {
        return count == null ? 0L : count;
    }

    private BigDecimal safeAmount(BigDecimal amount) {
        return (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }
}
