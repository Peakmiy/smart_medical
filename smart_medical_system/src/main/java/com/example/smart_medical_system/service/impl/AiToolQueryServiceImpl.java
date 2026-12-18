package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.PayMethod;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.enums.RefundStatus;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.AiToolQueryService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 供 AI 导诊 Agent 工具调用的内部只读聚合查询服务实现。
 * 统一负责：参数校验、结果聚合与截断、敏感字段脱敏。
 */
@Service
@RequiredArgsConstructor
public class AiToolQueryServiceImpl implements AiToolQueryService {

    private static final int MAX_DATE_RANGE_DAYS = 14;
    private static final int MAX_SCHEDULE_DETAILS = 20;
    private static final int DEFAULT_DOCTOR_LIMIT = 8;
    private static final int MAX_DOCTOR_LIMIT = 10;
    private static final int DEFAULT_APPOINTMENT_LIMIT = 10;
    private static final int MAX_APPOINTMENT_LIMIT = 15;
    private static final int MAX_INTRO_LENGTH = 120;
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final DepartmentCacheService departmentCacheService;
    private final ScheduleCacheService scheduleCacheService;
    private final DoctorMapper doctorMapper;
    private final AppointmentMapper appointmentMapper;
    private final PatientMapper patientMapper;
    private final AppointmentProperties appointmentProperties;

    @Override
    public Map<String, Object> queryScheduleAvailability(String dateStr,
                                                         String endDateStr,
                                                         String deptName,
                                                         String doctorName,
                                                         String period) {
        LocalDate startDate = parseDateOrDefault(dateStr, LocalDate.now());
        LocalDate endDate = (endDateStr == null || endDateStr.isBlank())
                ? startDate
                : parseDateOrDefault(endDateStr, startDate);
        if (endDate.isBefore(startDate)) {
            LocalDate tmp = startDate;
            startDate = endDate;
            endDate = tmp;
        }
        boolean rangeCapped = false;
        if (startDate.plusDays(MAX_DATE_RANGE_DAYS - 1L).isBefore(endDate)) {
            endDate = startDate.plusDays(MAX_DATE_RANGE_DAYS - 1L);
            rangeCapped = true;
        }

        String normalizedPeriod = normalizePeriod(period);
        List<Department> allDepartments = departmentCacheService.getAllDepartments();
        Map<Long, Department> deptMap = allDepartments.stream()
                .collect(Collectors.toMap(Department::getId, d -> d, (a, b) -> a, LinkedHashMap::new));

        boolean hasDeptFilter = deptName != null && !deptName.isBlank();
        boolean hasDoctorFilter = doctorName != null && !doctorName.isBlank();

        List<Department> targetDepts = allDepartments;
        if (hasDeptFilter) {
            targetDepts = matchDepartments(deptName, allDepartments);
            if (targetDepts.isEmpty()) {
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("mode", "DETAIL");
                empty.put("startDate", startDate.toString());
                empty.put("endDate", endDate.toString());
                empty.put("matchedDepartments", Collections.emptyList());
                empty.put("schedules", Collections.emptyList());
                empty.put("message", "本院未找到名称匹配「" + deptName.trim() + "」的科室。");
                return empty;
            }
        }
        Set<Long> targetDeptIds = targetDepts.stream().map(Department::getId).collect(Collectors.toSet());

        LambdaQueryWrapper<Doctor> docQw = new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getStatus, 1);
        if (hasDeptFilter && !targetDeptIds.isEmpty()) {
            docQw.in(Doctor::getDeptId, targetDeptIds);
        }
        List<Doctor> activeDoctors = doctorMapper.selectList(docQw);

        if (hasDoctorFilter) {
            String cleanedDoc = cleanDoctorName(doctorName);
            activeDoctors = activeDoctors.stream()
                    .filter(d -> d.getName() != null && d.getName().contains(cleanedDoc))
                    .toList();
            if (activeDoctors.isEmpty()) {
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("mode", "DETAIL");
                empty.put("startDate", startDate.toString());
                empty.put("endDate", endDate.toString());
                empty.put("schedules", Collections.emptyList());
                empty.put("message", "未找到在诊的「" + doctorName.trim() + "」医生。");
                return empty;
            }
        }

        Map<Long, Doctor> doctorMap = activeDoctors.stream()
                .collect(Collectors.toMap(Doctor::getId, d -> d, (a, b) -> a));

        List<Schedule> schedules = Collections.emptyList();
        if (!doctorMap.isEmpty()) {
            schedules = scheduleCacheService.getSchedulesByDateRange(startDate, endDate).stream()
                    .filter(s -> s.getDoctorId() != null && doctorMap.containsKey(s.getDoctorId()))
                    .filter(s -> normalizedPeriod == null || normalizedPeriod.equalsIgnoreCase(s.getPeriod()))
                    .toList();
        }

        int overallTotalSlots = 0;
        int overallRemainingSlots = 0;
        int overallActiveSchedules = 0;
        int overallSuspendedSchedules = 0;

        for (Schedule s : schedules) {
            if (Integer.valueOf(1).equals(s.getStatus())) {
                int maxP = safeInt(s.getMaxPatients());
                int resP = safeInt(s.getReservedCount());
                overallTotalSlots += maxP;
                overallRemainingSlots += Math.max(0, maxP - resP);
                overallActiveSchedules++;
            } else {
                overallSuspendedSchedules++;
            }
        }

        Map<String, Object> overall = new LinkedHashMap<>();
        overall.put("activeSchedules", overallActiveSchedules);
        overall.put("suspendedSchedules", overallSuspendedSchedules);
        overall.put("totalSlots", overallTotalSlots);
        overall.put("remainingSlots", overallRemainingSlots);
        overall.put("statusLabel", computeAvailabilityStatus(overallTotalSlots, overallRemainingSlots));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("startDate", startDate.toString());
        result.put("endDate", endDate.toString());
        if (normalizedPeriod != null) {
            result.put("period", normalizedPeriod);
            result.put("periodLabel", periodLabel(normalizedPeriod));
        }
        if (rangeCapped) {
            result.put("note", "单次最多查询 " + MAX_DATE_RANGE_DAYS + " 天内的排班号源，已自动截断日期范围。");
        }
        result.put("overall", overall);

        // 泛查模式：按科室汇总，不吐出上百条原始排班
        if (!hasDeptFilter && !hasDoctorFilter) {
            result.put("mode", "SUMMARY");
            Map<Long, List<Schedule>> byDept = new HashMap<>();
            for (Schedule s : schedules) {
                Doctor doc = doctorMap.get(s.getDoctorId());
                if (doc == null || doc.getDeptId() == null) continue;
                byDept.computeIfAbsent(doc.getDeptId(), k -> new ArrayList<>()).add(s);
            }

            List<Map<String, Object>> deptSummaries = new ArrayList<>();
            for (Department dept : allDepartments) {
                List<Schedule> deptSchedules = byDept.getOrDefault(dept.getId(), Collections.emptyList());
                int total = 0;
                int remaining = 0;
                Set<Long> availDoctorIds = new java.util.HashSet<>();
                for (Schedule s : deptSchedules) {
                    if (!Integer.valueOf(1).equals(s.getStatus())) continue;
                    int maxP = safeInt(s.getMaxPatients());
                    int rem = Math.max(0, maxP - safeInt(s.getReservedCount()));
                    total += maxP;
                    remaining += rem;
                    if (rem > 0) {
                        availDoctorIds.add(s.getDoctorId());
                    }
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("deptId", dept.getId());
                item.put("deptName", dept.getName());
                item.put("totalSlots", total);
                item.put("remainingSlots", remaining);
                item.put("availableDoctorsCount", availDoctorIds.size());
                item.put("statusLabel", computeAvailabilityStatus(total, remaining));
                deptSummaries.add(item);
            }
            result.put("departments", deptSummaries);
            result.put("tip", "当前为全院各科室汇总结果；如需查询某位医生或具体上下午余号，可指定科室名称或医生姓名。");
            return result;
        }

        // 明细模式：指定科室或医生，按日期/时段/余号排序并截断至 MAX_SCHEDULE_DETAILS
        result.put("mode", "DETAIL");
        if (hasDeptFilter) {
            result.put("matchedDepartments", targetDepts.stream().map(Department::getName).toList());
        }

        List<Schedule> sorted = schedules.stream()
                .sorted(Comparator
                        .comparing(Schedule::getScheduleDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(s -> PeriodEnum.AM.matchesIgnoreCase(s.getPeriod()) ? 0 : 1)
                        .thenComparing(s -> Integer.valueOf(1).equals(s.getStatus()) ? 0 : 1)
                        .thenComparing(s -> -Math.max(0, safeInt(s.getMaxPatients()) - safeInt(s.getReservedCount()))))
                .toList();

        int totalMatched = sorted.size();
        boolean truncated = totalMatched > MAX_SCHEDULE_DETAILS;
        List<Schedule> limited = truncated ? sorted.subList(0, MAX_SCHEDULE_DETAILS) : sorted;

        List<Map<String, Object>> detailList = new ArrayList<>(limited.size());
        for (Schedule s : limited) {
            Doctor doc = doctorMap.get(s.getDoctorId());
            Department dept = (doc != null && doc.getDeptId() != null) ? deptMap.get(doc.getDeptId()) : null;
            int maxP = safeInt(s.getMaxPatients());
            int resP = safeInt(s.getReservedCount());
            int rem = Integer.valueOf(1).equals(s.getStatus()) ? Math.max(0, maxP - resP) : 0;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("scheduleId", s.getId());
            row.put("date", s.getScheduleDate() != null ? s.getScheduleDate().toString() : null);
            row.put("period", s.getPeriod());
            row.put("periodLabel", periodLabel(s.getPeriod()));
            row.put("deptId", dept != null ? dept.getId() : null);
            row.put("deptName", dept != null ? dept.getName() : null);
            row.put("doctorId", doc != null ? doc.getId() : s.getDoctorId());
            row.put("doctorName", doc != null ? doc.getName() : null);
            row.put("doctorTitle", doc != null ? doc.getTitle() : null);
            row.put("consultationFee", resolveDoctorFee(doc));
            row.put("maxPatients", maxP);
            row.put("reservedCount", resP);
            row.put("remainingSlots", rem);
            row.put("statusLabel", !Integer.valueOf(1).equals(s.getStatus()) ? "已停诊" : (rem > 0 ? "可预约" : "已约满"));
            detailList.add(row);
        }

        result.put("totalMatched", totalMatched);
        result.put("truncated", truncated);
        result.put("schedules", detailList);
        return result;
    }

    @Override
    public Map<String, Object> searchDoctors(String deptName, String keyword, Integer limit) {
        int cap = normalizeLimit(limit, DEFAULT_DOCTOR_LIMIT, MAX_DOCTOR_LIMIT);
        List<Department> allDepartments = departmentCacheService.getAllDepartments();
        Map<Long, Department> deptMap = allDepartments.stream()
                .collect(Collectors.toMap(Department::getId, d -> d, (a, b) -> a));

        boolean hasDeptFilter = deptName != null && !deptName.isBlank();
        Set<Long> targetDeptIds = Collections.emptySet();
        if (hasDeptFilter) {
            List<Department> matchedDepts = matchDepartments(deptName, allDepartments);
            if (matchedDepts.isEmpty()) {
                Map<String, Object> empty = new LinkedHashMap<>();
                empty.put("totalMatched", 0);
                empty.put("truncated", false);
                empty.put("doctors", Collections.emptyList());
                empty.put("message", "本院未找到名称匹配「" + deptName.trim() + "」的科室。");
                return empty;
            }
            targetDeptIds = matchedDepts.stream().map(Department::getId).collect(Collectors.toSet());
        }

        LambdaQueryWrapper<Doctor> qw = new LambdaQueryWrapper<Doctor>().eq(Doctor::getStatus, 1);
        if (hasDeptFilter) {
            qw.in(Doctor::getDeptId, targetDeptIds);
        }
        List<Doctor> candidates = doctorMapper.selectList(qw);

        List<String> tokens = extractSearchTokens(keyword);
        List<Doctor> matched;
        if (tokens.isEmpty()) {
            matched = candidates.stream()
                    .sorted(Comparator.comparingInt(this::titleRank)
                            .thenComparing(Doctor::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
        } else {
            String rawKeyword = keyword.trim();
            matched = candidates.stream()
                    .map(d -> Map.entry(d, scoreDoctor(d, rawKeyword, tokens)))
                    .filter(e -> e.getValue() > 0)
                    .sorted(Comparator.<Map.Entry<Doctor, Integer>>comparingInt(Map.Entry::getValue).reversed()
                            .thenComparingInt(e -> titleRank(e.getKey())))
                    .map(Map.Entry::getKey)
                    .toList();
        }

        int totalMatched = matched.size();
        boolean truncated = totalMatched > cap;
        List<Doctor> limited = truncated ? matched.subList(0, cap) : matched;

        // 批量补充未来 7 天可约号源概况（复用按日排班缓存）
        Map<Long, List<Schedule>> upcomingByDoctor = new HashMap<>();
        if (!limited.isEmpty()) {
            LocalDate today = LocalDate.now();
            LocalDate end = today.plusDays(6);
            Set<Long> docIdSet = limited.stream().map(Doctor::getId).collect(Collectors.toSet());
            List<Schedule> upcoming = scheduleCacheService.getSchedulesByDateRange(today, end);
            for (Schedule s : upcoming) {
                if (s.getDoctorId() == null || !docIdSet.contains(s.getDoctorId())) continue;
                if (!Integer.valueOf(1).equals(s.getStatus())) continue;
                int rem = Math.max(0, safeInt(s.getMaxPatients()) - safeInt(s.getReservedCount()));
                if (rem > 0) {
                    upcomingByDoctor.computeIfAbsent(s.getDoctorId(), k -> new ArrayList<>()).add(s);
                }
            }
        }

        List<Map<String, Object>> doctorList = new ArrayList<>(limited.size());
        for (Doctor d : limited) {
            Department dept = d.getDeptId() != null ? deptMap.get(d.getDeptId()) : null;
            List<Schedule> availSchedules = upcomingByDoctor.getOrDefault(d.getId(), Collections.emptyList());
            availSchedules.sort(Comparator
                    .comparing(Schedule::getScheduleDate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(s -> PeriodEnum.AM.matchesIgnoreCase(s.getPeriod()) ? 0 : 1));
            int upcomingSlots = availSchedules.stream()
                    .mapToInt(s -> Math.max(0, safeInt(s.getMaxPatients()) - safeInt(s.getReservedCount())))
                    .sum();
            String nextAvailable = null;
            if (!availSchedules.isEmpty()) {
                Schedule first = availSchedules.get(0);
                int firstRem = Math.max(0, safeInt(first.getMaxPatients()) - safeInt(first.getReservedCount()));
                nextAvailable = first.getScheduleDate() + " " + periodLabel(first.getPeriod()) + "（余" + firstRem + "号）";
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("doctorId", d.getId());
            item.put("name", d.getName());
            item.put("title", d.getTitle());
            item.put("consultationFee", resolveDoctorFee(d));
            item.put("deptId", dept != null ? dept.getId() : d.getDeptId());
            item.put("deptName", dept != null ? dept.getName() : null);
            item.put("specialty", d.getSpecialty());
            item.put("intro", truncateText(d.getIntro(), MAX_INTRO_LENGTH));
            item.put("upcoming7DaysAvailableSlots", upcomingSlots);
            item.put("nextAvailable", nextAvailable);
            doctorList.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalMatched", totalMatched);
        result.put("truncated", truncated);
        result.put("doctors", doctorList);
        return result;
    }

    @Override
    public Map<String, Object> listPatientAppointments(Long patientId,
                                                       String status,
                                                       String dateStr,
                                                       boolean upcomingOnly,
                                                       Integer limit) {
        if (patientId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "未获取到当前患者身份");
        }
        int cap = normalizeLimit(limit, DEFAULT_APPOINTMENT_LIMIT, MAX_APPOINTMENT_LIMIT);

        LambdaQueryWrapper<Appointment> qw = new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getPatientId, patientId);

        List<String> normalizedStatuses = normalizeAppointmentStatuses(status);
        if (normalizedStatuses.size() == 1) {
            qw.eq(Appointment::getStatus, normalizedStatuses.get(0));
        } else if (normalizedStatuses.size() > 1) {
            qw.in(Appointment::getStatus, normalizedStatuses);
        }

        if (dateStr != null && !dateStr.isBlank()) {
            LocalDate targetDate = parseDateOrDefault(dateStr, null);
            qw.eq(Appointment::getAppointmentDate, targetDate);
        }
        if (upcomingOnly) {
            qw.ge(Appointment::getAppointmentDate, LocalDate.now())
                    .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode());
            qw.orderByAsc(Appointment::getAppointmentDate).orderByAsc(Appointment::getPeriod);
        } else {
            qw.orderByDesc(Appointment::getAppointmentDate).orderByDesc(Appointment::getCreateTime);
        }

        List<Appointment> allMatched = appointmentMapper.selectList(qw);
        int totalMatched = allMatched.size();
        boolean truncated = totalMatched > cap;
        List<Appointment> limited = truncated ? allMatched.subList(0, cap) : allMatched;

        Map<Long, Doctor> doctorMap = Collections.emptyMap();
        if (!limited.isEmpty()) {
            List<Long> docIds = limited.stream()
                    .map(Appointment::getDoctorId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!docIds.isEmpty()) {
                doctorMap = doctorMapper.selectBatchIds(docIds).stream()
                        .collect(Collectors.toMap(Doctor::getId, d -> d, (a, b) -> a));
            }
        }
        Map<Long, String> deptNameMap = departmentCacheService.getAllDepartments().stream()
                .collect(Collectors.toMap(Department::getId, Department::getName, (a, b) -> a));

        List<Map<String, Object>> items = new ArrayList<>(limited.size());
        for (Appointment a : limited) {
            Doctor doc = doctorMap.get(a.getDoctorId());
            String deptName = (doc != null && doc.getDeptId() != null) ? deptNameMap.get(doc.getDeptId()) : null;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("appointmentId", a.getId());
            row.put("appointmentDate", a.getAppointmentDate() != null ? a.getAppointmentDate().toString() : null);
            row.put("period", a.getPeriod());
            row.put("periodLabel", periodLabel(a.getPeriod()));
            row.put("status", a.getStatus());
            row.put("statusLabel", appointmentStatusLabel(a.getStatus()));
            row.put("deptName", deptName);
            row.put("doctorName", doc != null ? doc.getName() : null);
            row.put("doctorTitle", doc != null ? doc.getTitle() : null);
            row.put("fee", a.getFee() != null ? a.getFee().setScale(2, RoundingMode.HALF_UP) : null);
            row.put("payMethod", a.getPayMethod());
            row.put("payMethodLabel", PayMethod.formatLabel(a.getPayMethod()));
            row.put("refundStatus", a.getRefundStatus() != null ? a.getRefundStatus() : RefundStatus.NONE.getCode());
            row.put("refundTime", a.getRefundTime() != null ? a.getRefundTime().format(DT_FMT) : null);
            row.put("createTime", a.getCreateTime() != null ? a.getCreateTime().format(DT_FMT) : null);
            row.put("payTime", a.getPayTime() != null ? a.getPayTime().format(DT_FMT) : null);
            items.add(row);
        }

        Patient patient = patientMapper.selectById(patientId);
        String patientName = (patient != null && patient.getName() != null && !patient.getName().isBlank())
                ? patient.getName().trim()
                : null;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("patientName", patientName);
        result.put("totalMatched", totalMatched);
        result.put("truncated", truncated);
        result.put("appointments", items);
        return result;
    }

    // ---------- 辅助方法 ----------

    private LocalDate parseDateOrDefault(String raw, LocalDate defaultDate) {
        if (raw == null || raw.isBlank()) {
            return defaultDate;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "日期格式须为 YYYY-MM-DD，收到：" + raw);
        }
    }

    private String normalizePeriod(String period) {
        return PeriodEnum.parseFlexible(period).map(PeriodEnum::getCode).orElse(null);
    }

    private String periodLabel(String period) {
        return PeriodEnum.formatLabel(period);
    }

    private String computeAvailabilityStatus(int totalSlots, int remainingSlots) {
        if (totalSlots <= 0) return "暂无排班";
        if (remainingSlots <= 0) return "已约满";
        double ratio = (double) remainingSlots / totalSlots;
        if (remainingSlots >= 10 || ratio >= 0.30) return "充足";
        return "紧张";
    }

    private List<Department> matchDepartments(String deptName, List<Department> allDepartments) {
        String target = deptName.trim();
        List<Department> exact = allDepartments.stream()
                .filter(d -> d.getName() != null && d.getName().trim().equalsIgnoreCase(target))
                .toList();
        if (!exact.isEmpty()) return exact;

        return allDepartments.stream()
                .filter(d -> d.getName() != null && (d.getName().contains(target) || target.contains(d.getName().trim())))
                .toList();
    }

    private String cleanDoctorName(String raw) {
        return raw.trim().replaceAll("(主任医师|副主任医师|主治医师|住院医师|医生|医师|主任|大夫)$", "").trim();
    }

    private List<String> extractSearchTokens(String keyword) {
        if (keyword == null || keyword.isBlank()) return Collections.emptyList();
        return Arrays.stream(keyword.trim().split("[\\s,，、;；/]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private int scoreDoctor(Doctor d, String rawKeyword, List<String> tokens) {
        int score = 0;
        String name = safeStr(d.getName());
        String specialty = safeStr(d.getSpecialty());
        String title = safeStr(d.getTitle());
        String intro = safeStr(d.getIntro());
        String cleanedRaw = cleanDoctorName(rawKeyword);

        if (!cleanedRaw.isEmpty() && name.equals(cleanedRaw)) score += 100;
        else if (!cleanedRaw.isEmpty() && name.contains(cleanedRaw)) score += 60;
        if (specialty.contains(rawKeyword)) score += 50;

        for (String tok : tokens) {
            String cleanTok = cleanDoctorName(tok);
            if (!cleanTok.isEmpty() && name.contains(cleanTok)) score += 30;
            if (specialty.contains(tok)) score += 20;
            if (title.contains(tok)) score += 12;
            if (intro.contains(tok)) score += 8;
        }
        return score;
    }

    private int titleRank(Doctor d) {
        String t = safeStr(d.getTitle());
        if (t.contains("主任医师") && !t.contains("副")) return 1;
        if (t.contains("副主任医师")) return 2;
        if (t.contains("主治医师")) return 3;
        return 4;
    }

    private List<String> normalizeAppointmentStatuses(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        List<String> list = new ArrayList<>();
        for (String part : raw.split("[,，\\s]+")) {
            String s = part.trim().toUpperCase(Locale.ROOT);
            if (s.isEmpty()) continue;
            AppointmentStatus matched = AppointmentStatus.fromCode(s).orElse(null);
            if (matched != null) {
                list.add(matched.getCode());
                continue;
            }
            switch (s) {
                case "待支付", "未支付" -> list.add(AppointmentStatus.UNPAID.getCode());
                case "已支付", "待就诊" -> list.add(AppointmentStatus.PAID.getCode());
                case "就诊中", "进行中" -> list.add(AppointmentStatus.IN_PROGRESS.getCode());
                case "已完成" -> list.add(AppointmentStatus.COMPLETED.getCode());
                case "CANCELED", "已取消" -> list.add(AppointmentStatus.CANCELLED.getCode());
                default -> list.add(s);
            }
        }
        return list;
    }

    private String appointmentStatusLabel(String status) {
        if (status == null) return "";
        return AppointmentStatus.fromCode(status)
                .map(s -> switch (s) {
                    case UNPAID -> "待支付";
                    case PAID -> "已支付（待就诊）";
                    case IN_PROGRESS -> "就诊中";
                    case COMPLETED -> "已完成";
                    case CANCELLED -> "已取消";
                })
                .orElse(status);
    }

    private int normalizeLimit(Integer limit, int defaultVal, int maxVal) {
        if (limit == null || limit <= 0) return defaultVal;
        return Math.min(limit, maxVal);
    }

    private int safeInt(Integer v) {
        return v == null ? 0 : v;
    }

    private String safeStr(String s) {
        return s == null ? "" : s;
    }

    private BigDecimal resolveDoctorFee(Doctor doctor) {
        if (doctor == null) {
            return null;
        }
        if (doctor.getConsultationFee() != null && doctor.getConsultationFee().compareTo(BigDecimal.ZERO) >= 0) {
            return doctor.getConsultationFee().setScale(2, RoundingMode.HALF_UP);
        }
        if (appointmentProperties != null) {
            return appointmentProperties.resolveDefaultFeeByTitle(doctor.getTitle());
        }
        return new BigDecimal("15.00");
    }

    private String truncateText(String text, int maxLen) {
        if (text == null) return null;
        String trimmed = text.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen) + "...";
    }
}
