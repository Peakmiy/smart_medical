package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.DepartmentStatItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.PeriodItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.StatusItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.Summary;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.TitleItem;
import com.example.smart_medical_system.dto.AdminStatisticsOverviewVO.TrendPoint;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Schedule;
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

        List<Department> departments = safeList(departmentMapper.selectList(
                new LambdaQueryWrapper<Department>().orderByAsc(Department::getSortOrder, Department::getId)));
        List<Doctor> doctors = safeList(doctorMapper.selectList(null));
        List<Appointment> appointments = safeList(appointmentMapper.selectList(null));

        LocalDate upcomingEnd = today.plusDays(6);
        List<Schedule> upcomingSchedules = safeList(scheduleMapper.selectList(
                new LambdaQueryWrapper<Schedule>()
                        .ge(Schedule::getScheduleDate, today)
                        .le(Schedule::getScheduleDate, upcomingEnd)
                        .eq(Schedule::getStatus, 1)));

        long patientCount = safeCount(patientMapper.selectCount(null));
        long medicineCount = safeCount(medicineMapper.selectCount(null));
        long consultationCount = safeCount(consultationMapper.selectCount(null));
        long completedConsultationCount = safeCount(consultationMapper.selectCount(
                new LambdaQueryWrapper<Consultation>().eq(Consultation::getStatus, ConsultationStatus.COMPLETED.getCode())));
        long aiDiagnosisCount = safeCount(aiDiagnosisMapper.selectCount(null));

        // 1. 医生与科室映射、职称统计
        Map<Long, Long> doctorDeptMap = new HashMap<>(doctors.size());
        Map<Long, Integer> deptActiveDoctorCount = new HashMap<>();
        Map<String, Long> titleCounts = new LinkedHashMap<>();
        long activeDoctorCount = 0;

        for (Doctor doc : doctors) {
            if (doc.getId() != null && doc.getDeptId() != null) {
                doctorDeptMap.put(doc.getId(), doc.getDeptId());
            }
            if (Integer.valueOf(1).equals(doc.getStatus())) {
                activeDoctorCount++;
                if (doc.getDeptId() != null) {
                    deptActiveDoctorCount.merge(doc.getDeptId(), 1, Integer::sum);
                }
                String title = (doc.getTitle() == null || doc.getTitle().isBlank()) ? "其他医师" : doc.getTitle().trim();
                titleCounts.merge(title, 1L, Long::sum);
            }
        }

        // 2. 预约维度一次遍历聚合（状态、时段、科室、今日、趋势）
        long totalAppointments = appointments.size();
        long paidAppointments = 0;
        long completedAppointments = 0;
        long inProgressAppointments = 0;
        long unpaidAppointments = 0;
        long cancelledAppointments = 0;
        long todayAppointments = 0;
        long amCount = 0;
        long pmCount = 0;

        Map<Long, Long> deptApptCount = new HashMap<>();
        Map<Long, Long> deptPaidCount = new HashMap<>();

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

        Map<LocalDate, int[]> dailyBuckets = new LinkedHashMap<>();
        for (LocalDate d = trendStart; !d.isAfter(trendEnd); d = d.plusDays(1)) {
            dailyBuckets.put(d, new int[3]); // [0]=total, [1]=paid, [2]=completed
        }

        for (Appointment appt : appointments) {
            boolean isPaid = appt.getPayTime() != null;
            if (isPaid) {
                paidAppointments++;
            }

            AppointmentStatus apptStatus = AppointmentStatus.fromCode(appt.getStatus()).orElse(null);
            if (apptStatus != null) {
                switch (apptStatus) {
                    case COMPLETED -> completedAppointments++;
                    case IN_PROGRESS -> inProgressAppointments++;
                    case UNPAID -> unpaidAppointments++;
                    case CANCELLED -> cancelledAppointments++;
                    case PAID -> {
                        // PAID 状态在下方按状态单独统计
                    }
                }
            }

            if (PeriodEnum.AM.matchesIgnoreCase(appt.getPeriod())) {
                amCount++;
            } else if (PeriodEnum.PM.matchesIgnoreCase(appt.getPeriod())) {
                pmCount++;
            }

            LocalDate apptDate = appt.getAppointmentDate();
            if (today.equals(apptDate)) {
                todayAppointments++;
            }

            if (apptDate != null) {
                int[] bucket = dailyBuckets.get(apptDate);
                if (bucket != null) {
                    bucket[0]++;
                    if (isPaid) {
                        bucket[1]++;
                    }
                    if (apptStatus == AppointmentStatus.COMPLETED) {
                        bucket[2]++;
                    }
                }
            }

            Long deptId = doctorDeptMap.get(appt.getDoctorId());
            if (deptId != null) {
                deptApptCount.merge(deptId, 1L, Long::sum);
                if (isPaid) {
                    deptPaidCount.merge(deptId, 1L, Long::sum);
                }
            }
        }

        long paidWaitingCount = appointments.stream()
                .filter(a -> AppointmentStatus.PAID.matches(a.getStatus()))
                .count();

        // 3. 未来 7 天排班号源负载按科室聚合
        Map<Long, Integer> deptUpcomingCapacity = new HashMap<>();
        Map<Long, Integer> deptUpcomingReserved = new HashMap<>();
        long totalUpcomingCapacity = 0;
        long totalUpcomingReserved = 0;

        for (Schedule schedule : upcomingSchedules) {
            int cap = schedule.getMaxPatients() == null ? 0 : Math.max(0, schedule.getMaxPatients());
            int res = schedule.getReservedCount() == null ? 0 : Math.max(0, schedule.getReservedCount());
            totalUpcomingCapacity += cap;
            totalUpcomingReserved += res;

            Long deptId = doctorDeptMap.get(schedule.getDoctorId());
            if (deptId != null) {
                deptUpcomingCapacity.merge(deptId, cap, Integer::sum);
                deptUpcomingReserved.merge(deptId, res, Integer::sum);
            }
        }

        // 4. 组装趋势数据
        List<TrendPoint> trend = new ArrayList<>(dailyBuckets.size());
        int idx = 0;
        for (Map.Entry<LocalDate, int[]> entry : dailyBuckets.entrySet()) {
            LocalDate date = entry.getKey();
            int[] counts = entry.getValue();
            String label = "week".equals(normalizedRange)
                    ? WEEKDAY_LABELS[idx] + " (" + date.format(SHORT_DATE_FMT) + ")"
                    : date.format(SHORT_DATE_FMT);
            trend.add(new TrendPoint(date.toString(), label, counts[0], counts[1], counts[2]));
            idx++;
        }

        // 5. 组装状态分布
        List<StatusItem> statusDistribution = List.of(
                new StatusItem(AppointmentStatus.COMPLETED.getCode(), "已完成", completedAppointments),
                new StatusItem(AppointmentStatus.PAID.getCode(), "已支付待诊", paidWaitingCount),
                new StatusItem(AppointmentStatus.IN_PROGRESS.getCode(), "就诊中", inProgressAppointments),
                new StatusItem(AppointmentStatus.UNPAID.getCode(), "待支付", unpaidAppointments),
                new StatusItem(AppointmentStatus.CANCELLED.getCode(), "已取消", cancelledAppointments)
        );

        // 6. 组装各科室统计（按预约量、未来已约、医生数降序）
        List<DepartmentStatItem> departmentStats = new ArrayList<>(departments.size());
        for (Department dept : departments) {
            Long deptId = dept.getId();
            int docCnt = deptActiveDoctorCount.getOrDefault(deptId, 0);
            long apptCnt = deptApptCount.getOrDefault(deptId, 0L);
            long paidCnt = deptPaidCount.getOrDefault(deptId, 0L);
            int upCap = deptUpcomingCapacity.getOrDefault(deptId, 0);
            int upRes = deptUpcomingReserved.getOrDefault(deptId, 0);
            departmentStats.add(new DepartmentStatItem(
                    deptId,
                    dept.getName(),
                    docCnt,
                    apptCnt,
                    paidCnt,
                    upCap,
                    upRes,
                    calcRate(upRes, upCap)
            ));
        }
        departmentStats.sort(Comparator
                .comparingLong(DepartmentStatItem::getAppointmentCount).reversed()
                .thenComparingInt(DepartmentStatItem::getUpcomingReserved).reversed()
                .thenComparingInt(DepartmentStatItem::getDoctorCount).reversed());

        // 7. 时段分布与职称分布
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
                calcRate(totalUpcomingReserved, totalUpcomingCapacity)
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

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }
}
