package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AppointmentProperties;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AppointmentConfigVO;
import com.example.smart_medical_system.dto.AppointmentCreateRequest;
import com.example.smart_medical_system.dto.AppointmentVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.ConsultationStatus;
import com.example.smart_medical_system.enums.PayMethod;
import com.example.smart_medical_system.enums.RefundStatus;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentLockService;
import com.example.smart_medical_system.service.AppointmentService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentServiceImpl implements AppointmentService {
    private static final int DB_FALLBACK_BATCH_SIZE = 100;
    private static final DateTimeFormatter TRADE_NO_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final DepartmentCacheService departmentCacheService;
    private final ConsultationMapper consultationMapper;
    private final PatientMapper patientMapper;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentDelayQueueService delayQueueService;
    private final AppointmentLockService appointmentLockService;
    private final AppointmentStockService appointmentStockService;
    private final RealtimeNotificationService realtimeNotificationService;
    private final AppointmentProperties appointmentProperties;
    private final PlatformTransactionManager transactionManager;

    @Override
    public Appointment create(Long patientId, AppointmentCreateRequest req) {
        AppointmentStockService.PreDeductStatus preDeduct =
                appointmentStockService.tryPreDeduct(patientId, req.getScheduleId());

        if (preDeduct == AppointmentStockService.PreDeductStatus.OUT_OF_STOCK) {
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "该时段号源已满");
        }
        if (preDeduct == AppointmentStockService.PreDeductStatus.ALREADY_BOOKED) {
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "您已预约该时段，请勿重复挂号");
        }
        if (preDeduct == AppointmentStockService.PreDeductStatus.SUCCESS) {
            return createWithPreDeductedStock(patientId, req);
        }
        // Redis 不可用或预扣开关关闭时，自动降级走原「分布式短锁 + DB 原子扣减」链路
        return createWithDbFallback(patientId, req);
    }

    private Appointment createWithPreDeductedStock(Long patientId, AppointmentCreateRequest req) {
        Appointment appt;
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            appt = tx.execute(status -> doCreateAppointment(patientId, req));
        } catch (DuplicateKeyException e) {
            // 数据库已存在有效预约：仅归还多扣的 stock，保留 booked 集合中的 patientId
            log.warn("Duplicate active appointment blocked by DB unique index after pre-deduct | patientId={} | scheduleId={}",
                    patientId, req.getScheduleId());
            appointmentStockService.rollbackStock(req.getScheduleId(), patientId, false);
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "您已预约该时段，请勿重复挂号");
        } catch (BusinessException e) {
            handlePreDeductBusinessFailure(req.getScheduleId(), patientId, e);
            throw e;
        } catch (RuntimeException e) {
            appointmentStockService.rollbackStock(req.getScheduleId(), patientId, true);
            throw e;
        }

        // 预扣模式下实时余号已由 Redis appt:stock 反映，无需淘汰静态排班大缓存
        if (appt != null) {
            afterAppointmentCreated(appt, false);
        }
        return appt;
    }

    private Appointment createWithDbFallback(Long patientId, AppointmentCreateRequest req) {
        // 锁包裹在数据库事务外层：保证前一个请求事务完全 commit 后才释放锁，避免读到未提交状态导致重复挂号
        AppointmentLockService.LockHandle lock = appointmentLockService.tryLockCreate(patientId, req.getScheduleId());
        if (!lock.acquired()) {
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "您的挂号请求正在处理中，请勿重复提交");
        }
        Appointment appt;
        try {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            appt = tx.execute(status -> doCreateAppointment(patientId, req));
        } catch (DuplicateKeyException e) {
            // 数据库唯一索引 uk_patient_schedule_active 终极兜底（例如 Redis 锁降级场景下的并发穿透）
            log.warn("Duplicate active appointment blocked by DB unique index | patientId={} | scheduleId={}",
                    patientId, req.getScheduleId());
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "您已预约该时段，请勿重复挂号");
        } finally {
            appointmentLockService.unlock(lock);
        }

        // 降级直连 DB 模式未更新 Redis stock，需在事务提交且释放防重锁后失效静态排班缓存
        if (appt != null) {
            afterAppointmentCreated(appt, true);
        }
        return appt;
    }

    private void handlePreDeductBusinessFailure(Long scheduleId, Long patientId, BusinessException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        if (msg.contains("请勿重复挂号")) {
            // DB 中已有有效预约，归还库存但保留已预约集合中的患者记录
            appointmentStockService.rollbackStock(scheduleId, patientId, false);
        } else if (msg.contains("号源已满") || msg.contains("号源不可用") || msg.contains("已停诊")) {
            // 说明 Redis 库存与 DB 存在漂移或排班刚停诊，直接以 DB 为准校准/清理，不把漂移库存加回
            appointmentStockService.syncSchedule(scheduleId);
        } else {
            appointmentStockService.rollbackStock(scheduleId, patientId, true);
        }
    }

    private Appointment doCreateAppointment(Long patientId, AppointmentCreateRequest req) {
        Schedule schedule = scheduleMapper.selectById(req.getScheduleId());
        if (schedule == null || !Integer.valueOf(1).equals(schedule.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "号源不可用或已停诊");
        }
        if (schedule.getScheduleDate() != null && schedule.getScheduleDate().isBefore(LocalDate.now())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不能预约已过期的排班");
        }
        Doctor doctor = doctorMapper.selectById(schedule.getDoctorId());
        if (doctor == null || !Integer.valueOf(1).equals(doctor.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该医生当前不可预约");
        }
        // 防止同一患者重复预约同一排班
        Long dupCount = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getPatientId, patientId)
                .eq(Appointment::getScheduleId, schedule.getId())
                .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode()));
        if (dupCount != null && dupCount > 0) {
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "您已预约该时段，请勿重复挂号");
        }

        // 先原子扣减号源（直接获取行排他锁，避免先插外键子表再更新父表引发 InnoDB 锁升级死锁）
        int rows = scheduleMapper.update(null, new LambdaUpdateWrapper<Schedule>()
                .eq(Schedule::getId, schedule.getId())
                .eq(Schedule::getStatus, 1)
                .apply("reserved_count < max_patients")
                .setSql("reserved_count = reserved_count + 1, update_time = NOW()"));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.APPOINTMENT_CONFLICT, "该时段号源已满");
        }

        // 以服务端排班记录与医生挂号费为准写入预约快照，防止客户端篡改医生/日期/时段/金额
        BigDecimal fee = resolveDoctorFee(doctor);
        boolean isFree = fee.compareTo(BigDecimal.ZERO) == 0;
        LocalDateTime now = LocalDateTime.now();
        Appointment appt = new Appointment();
        appt.setPatientId(patientId);
        appt.setDoctorId(schedule.getDoctorId());
        appt.setScheduleId(schedule.getId());
        appt.setAppointmentDate(schedule.getScheduleDate());
        appt.setPeriod(schedule.getPeriod());
        appt.setFee(fee);
        appt.setRefundStatus(RefundStatus.NONE.getCode());
        if (isFree) {
            appt.setStatus(AppointmentStatus.PAID.getCode());
            appt.setPayMethod(PayMethod.FREE.getCode());
            appt.setPayTime(now);
            appt.setPayTradeNo(generateTradeNo(now));
        } else {
            appt.setStatus(AppointmentStatus.UNPAID.getCode());
        }
        appt.setCreateTime(now);
        appt.setUpdateTime(now);
        appointmentMapper.insert(appt);
        return appt;
    }

    private void afterAppointmentCreated(Appointment appt, boolean evictScheduleCache) {
        if (evictScheduleCache) {
            try {
                scheduleCacheService.evict(appt.getDoctorId(), appt.getAppointmentDate());
            } catch (Exception e) {
                log.warn("Post-create schedule cache evict failed | appointmentId={} | err={}", appt.getId(), e.getMessage());
            }
        }
        try {
            LocalDateTime expireAt = resolvePayExpireTime(appt);
            if (expireAt != null) {
                delayQueueService.enqueue(appt.getId(), expireAt);
            }
        } catch (Exception e) {
            log.warn("Post-create delay queue enqueue failed | appointmentId={} | err={}", appt.getId(), e.getMessage());
        }
        try {
            realtimeNotificationService.notifyDoctorAppointmentCreated(appt);
            if (AppointmentStatus.PAID.matches(appt.getStatus())) {
                realtimeNotificationService.notifyDoctorAppointmentPaid(appt);
            }
        } catch (Exception e) {
            log.warn("Post-create doctor notification failed | appointmentId={} | err={}", appt.getId(), e.getMessage());
        }
    }

    @Override
    @Transactional
    public void pay(Long appointmentId, Long patientId) {
        pay(appointmentId, patientId, null);
    }

    @Override
    @Transactional
    public Appointment pay(Long appointmentId, Long patientId, String rawPayMethod) {
        PayMethod selectedMethod = resolvePayMethodForPayment(rawPayMethod);
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getPatientId().equals(patientId)) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        // 支付前校验排班是否已停诊，避免并发停诊时继续支付
        if (appt.getScheduleId() != null) {
            Schedule schedule = scheduleMapper.selectById(appt.getScheduleId());
            if (schedule != null && !Integer.valueOf(1).equals(schedule.getStatus())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班已停诊，无法继续支付");
            }
        }
        // 支付前惰性超时校验：即便定时任务尚未扫到，超时订单也不允许再支付，立即在独立事务中释放号源
        if (AppointmentStatus.UNPAID.matches(appt.getStatus()) && isExpired(appt, LocalDateTime.now())) {
            cancelIfExpired(appointmentId);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预约已超过支付时限，已自动取消并释放号源");
        }
        LocalDateTime now = LocalDateTime.now();
        PayMethod effectiveMethod = (appt.getFee() != null && appt.getFee().compareTo(BigDecimal.ZERO) == 0)
                ? PayMethod.FREE
                : selectedMethod;
        String tradeNo = generateTradeNo(now);
        int rows = appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                .eq(Appointment::getId, appointmentId)
                .eq(Appointment::getPatientId, patientId)
                .eq(Appointment::getStatus, AppointmentStatus.UNPAID.getCode())
                .set(Appointment::getStatus, AppointmentStatus.PAID.getCode())
                .set(Appointment::getPayMethod, effectiveMethod.getCode())
                .set(Appointment::getPayTradeNo, tradeNo)
                .set(Appointment::getPayTime, now)
                .set(Appointment::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约状态不可支付");
        }
        appt.setStatus(AppointmentStatus.PAID.getCode());
        appt.setPayMethod(effectiveMethod.getCode());
        appt.setPayTradeNo(tradeNo);
        appt.setPayTime(now);
        appt.setUpdateTime(now);
        delayQueueService.remove(appointmentId);
        realtimeNotificationService.notifyDoctorAppointmentPaid(appt);
        return appt;
    }

    @Override
    @Transactional
    public void cancel(Long appointmentId, Long patientId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getPatientId().equals(patientId)) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        if (!AppointmentStatus.isCancellable(appt.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "就诊中、已完成或已取消的预约无法取消");
        }
        // 按当前状态分支做原子条件更新，避免并发支付+取消导致漏标退款或多次退号
        LocalDateTime now = LocalDateTime.now();
        boolean cancelled = false;
        if (AppointmentStatus.UNPAID.matches(appt.getStatus())) {
            int rows = appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                    .eq(Appointment::getId, appointmentId)
                    .eq(Appointment::getPatientId, patientId)
                    .eq(Appointment::getStatus, AppointmentStatus.UNPAID.getCode())
                    .set(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                    .set(Appointment::getRefundStatus, RefundStatus.NONE.getCode())
                    .set(Appointment::getCancelReason, "患者主动取消")
                    .set(Appointment::getUpdateTime, now));
            if (rows > 0) {
                cancelled = true;
            } else {
                appt = appointmentMapper.selectById(appointmentId);
                if (appt == null || !appt.getPatientId().equals(patientId)) {
                    throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
                }
            }
        }
        if (!cancelled && AppointmentStatus.PAID.matches(appt.getStatus())) {
            boolean needRefund = appt.getFee() != null && appt.getFee().compareTo(BigDecimal.ZERO) > 0;
            LambdaUpdateWrapper<Appointment> updateWrapper = new LambdaUpdateWrapper<Appointment>()
                    .eq(Appointment::getId, appointmentId)
                    .eq(Appointment::getPatientId, patientId)
                    .eq(Appointment::getStatus, AppointmentStatus.PAID.getCode())
                    .set(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                    .set(Appointment::getRefundStatus, needRefund ? RefundStatus.REFUNDED.getCode() : RefundStatus.NONE.getCode())
                    .set(Appointment::getCancelReason, "患者主动取消")
                    .set(Appointment::getUpdateTime, now);
            if (needRefund) {
                updateWrapper.set(Appointment::getRefundTime, now);
            }
            int rows = appointmentMapper.update(null, updateWrapper);
            if (rows > 0) {
                cancelled = true;
            }
        }
        if (!cancelled) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约状态不可取消");
        }
        releaseScheduleSlot(appt);
        delayQueueService.remove(appointmentId);
        realtimeNotificationService.notifyDoctorAppointmentCancelled(appt);
    }

    @Override
    public Page<Appointment> listByPatient(Long patientId, String status, int page, int size) {
        return listByPatient(patientId, status, null, null, null, null, page, size);
    }

    @Override
    public Page<Appointment> listByPatient(Long patientId, String status, String doctorName, Long deptId,
                                           LocalDate startDate, LocalDate endDate, int page, int size) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        String trimmedDoctorName = doctorName == null ? null : doctorName.trim();
        boolean hasDoctorName = trimmedDoctorName != null && !trimmedDoctorName.isEmpty();
        List<Long> matchedDoctorIds = null;
        if (hasDoctorName || deptId != null) {
            LambdaQueryWrapper<Doctor> doctorQw = new LambdaQueryWrapper<>();
            if (hasDoctorName) {
                String strippedName = trimmedDoctorName.endsWith("医生")
                        ? trimmedDoctorName.substring(0, trimmedDoctorName.length() - 2).trim()
                        : "";
                if (!strippedName.isEmpty()) {
                    doctorQw.and(w -> w.like(Doctor::getName, trimmedDoctorName)
                            .or()
                            .like(Doctor::getName, strippedName));
                } else {
                    doctorQw.like(Doctor::getName, trimmedDoctorName);
                }
            }
            if (deptId != null) {
                doctorQw.eq(Doctor::getDeptId, deptId);
            }
            List<Doctor> matchedDoctors = doctorMapper.selectList(doctorQw);
            if (matchedDoctors == null || matchedDoctors.isEmpty()) {
                return new Page<>(page, size, 0);
            }
            matchedDoctorIds = matchedDoctors.stream()
                    .map(Doctor::getId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (matchedDoctorIds.isEmpty()) {
                return new Page<>(page, size, 0);
            }
        }

        LambdaQueryWrapper<Appointment> qw = new LambdaQueryWrapper<>();
        qw.eq(Appointment::getPatientId, patientId);
        applyStatusFilter(qw, status);
        if (matchedDoctorIds != null) {
            qw.in(Appointment::getDoctorId, matchedDoctorIds);
        }
        if (startDate != null) {
            qw.ge(Appointment::getAppointmentDate, startDate);
        }
        if (endDate != null) {
            qw.le(Appointment::getAppointmentDate, endDate);
        }
        qw.orderByDesc(Appointment::getCreateTime);
        return appointmentMapper.selectPage(new Page<>(page, size), qw);
    }

    @Override
    public Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, int page, int size) {
        return listByPatientWithDetail(patientId, status, null, null, null, null, page, size);
    }

    @Override
    public Page<AppointmentVO> listByPatientWithDetail(Long patientId, String status, String doctorName, Long deptId,
                                                       LocalDate startDate, LocalDate endDate, int page, int size) {
        Page<Appointment> p = listByPatient(patientId, status, doctorName, deptId, startDate, endDate, page, size);
        List<Appointment> records = p.getRecords();
        if (records.isEmpty()) {
            return new Page<>(p.getCurrent(), p.getSize(), p.getTotal());
        }
        List<Long> doctorIds = records.stream().map(Appointment::getDoctorId).distinct().collect(Collectors.toList());
        Map<Long, Doctor> doctorMap = doctorMapper.selectBatchIds(doctorIds).stream()
                .collect(Collectors.toMap(Doctor::getId, d -> d, (a, b) -> a));
        Map<Long, String> deptNameMap = loadDepartmentNameMap();
        Page<AppointmentVO> voPage = new Page<>(p.getCurrent(), p.getSize(), p.getTotal());
        voPage.setRecords(records.stream().map(a -> {
            Doctor doc = doctorMap.get(a.getDoctorId());
            String dName = doc == null ? null : doc.getName();
            String title = doc == null ? null : doc.getTitle();
            String avatar = doc == null ? null : doc.getAvatar();
            String deptName = doc == null ? null : deptNameMap.get(doc.getDeptId());
            return AppointmentVO.from(a, dName, title, deptName, resolvePayExpireTime(a), avatar);
        }).collect(Collectors.toList()));
        return voPage;
    }

    @Override
    public Page<Appointment> listByDoctor(Long doctorId, String status, int page, int size) {
        return listByDoctor(doctorId, status, null, page, size);
    }

    @Override
    public Page<Appointment> listByDoctor(Long doctorId, String status, LocalDate appointmentDate, int page, int size) {
        LambdaQueryWrapper<Appointment> qw = new LambdaQueryWrapper<>();
        qw.eq(Appointment::getDoctorId, doctorId);
        applyStatusFilter(qw, status);
        if (appointmentDate != null) {
            qw.eq(Appointment::getAppointmentDate, appointmentDate);
        }
        qw.orderByDesc(Appointment::getCreateTime);
        Page<Appointment> result = appointmentMapper.selectPage(new Page<>(page, size), qw);
        fillPatientInfo(result.getRecords());
        return result;
    }

    private void fillPatientInfo(List<Appointment> records) {
        if (records == null || records.isEmpty()) return;
        Set<Long> patientIds = records.stream()
                .map(Appointment::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Patient> patientMap = new HashMap<>();
        if (!patientIds.isEmpty()) {
            List<Patient> patients = patientMapper.selectBatchIds(patientIds);
            if (patients != null) {
                for (Patient p : patients) {
                    if (p != null && p.getId() != null) {
                        patientMap.put(p.getId(), p);
                    }
                }
            }
        }
        for (Appointment appt : records) {
            Long pid = appt.getPatientId();
            Patient p = pid == null ? null : patientMap.get(pid);
            appt.setPatientName(resolvePatientDisplayName(p, pid));
            if (p != null) {
                appt.setPatientGender(p.getGender());
                appt.setPatientAge(p.getAge());
                appt.setPatientAvatar(p.getAvatar());
            }
        }
    }

    private String resolvePatientDisplayName(Patient p, Long patientId) {
        if (p != null && p.getName() != null && !p.getName().isBlank()) {
            return p.getName().trim();
        }
        if (p != null && p.getPhone() != null && !p.getPhone().isBlank()) {
            String trimmed = p.getPhone().trim();
            if (trimmed.length() >= 7) {
                return "用户" + trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
            }
            return "用户" + trimmed;
        }
        return patientId != null ? "患者 #" + patientId : null;
    }

    @Override
    @Transactional
    public void confirmAppointment(Long appointmentId, Long doctorId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !appt.getDoctorId().equals(doctorId)) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        int rows = appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                .eq(Appointment::getId, appointmentId)
                .eq(Appointment::getDoctorId, doctorId)
                .eq(Appointment::getStatus, AppointmentStatus.PAID.getCode())
                .set(Appointment::getStatus, AppointmentStatus.IN_PROGRESS.getCode())
                .set(Appointment::getUpdateTime, LocalDateTime.now()));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约状态不可接诊，需先完成支付");
        }

        Long existing = consultationMapper.selectCount(new LambdaQueryWrapper<Consultation>()
                .eq(Consultation::getAppointmentId, appointmentId));
        if (existing == null || existing == 0) {
            Consultation c = new Consultation();
            c.setAppointmentId(appointmentId);
            c.setPatientId(appt.getPatientId());
            c.setDoctorId(doctorId);
            c.setStatus(ConsultationStatus.IN_PROGRESS.getCode());
            c.setStartTime(LocalDateTime.now());
            consultationMapper.insert(c);
        }
        realtimeNotificationService.notifyPatientAppointmentConfirmed(appt);
    }

    @Override
    public Appointment getById(Long id) {
        return appointmentMapper.selectById(id);
    }

    @Override
    public AppointmentVO getDetailById(Long id, Long currentUserId, String currentRole) {
        Appointment appt = appointmentMapper.selectById(id);
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(currentRole) && appt.getPatientId().equals(currentUserId))
                || (AuthContext.ROLE_DOCTOR.equals(currentRole) && appt.getDoctorId().equals(currentUserId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限查看该预约记录");
        }
        Doctor doc = doctorMapper.selectById(appt.getDoctorId());
        String dName = doc == null ? null : doc.getName();
        String title = doc == null ? null : doc.getTitle();
        String avatar = doc == null ? null : doc.getAvatar();
        String deptName = (doc != null && doc.getDeptId() != null)
                ? loadDepartmentNameMap().get(doc.getDeptId())
                : null;
        return AppointmentVO.from(appt, dName, title, deptName, resolvePayExpireTime(appt), avatar);
    }

    private Map<Long, String> loadDepartmentNameMap() {
        List<Department> all = departmentCacheService.getAllDepartments();
        if (all == null || all.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> map = new HashMap<>(all.size());
        for (Department d : all) {
            if (d != null && d.getId() != null) {
                map.put(d.getId(), d.getName());
            }
        }
        return map;
    }

    @Override
    public boolean cancelIfExpired(Long appointmentId) {
        if (appointmentId == null) {
            return false;
        }
        TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
        requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Boolean cancelled = requiresNewTx.execute(status -> doCancelIfExpired(appointmentId));
        return Boolean.TRUE.equals(cancelled);
    }

    @Override
    public int cancelExpiredInDatabase() {
        LocalDateTime cutoff = LocalDateTime.now()
                .minusMinutes(appointmentProperties.getEffectiveUnpaidTimeoutMinutes());
        List<Appointment> expiredList = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getStatus, AppointmentStatus.UNPAID.getCode())
                        .le(Appointment::getCreateTime, cutoff)
                        .orderByAsc(Appointment::getCreateTime)
                        .last("LIMIT " + DB_FALLBACK_BATCH_SIZE));
        if (expiredList == null || expiredList.isEmpty()) {
            return 0;
        }
        int cancelledCount = 0;
        for (Appointment appt : expiredList) {
            try {
                if (cancelIfExpired(appt.getId())) {
                    cancelledCount++;
                }
            } catch (Exception e) {
                log.error("DB fallback cancel failed | appointmentId={}", appt.getId(), e);
            }
        }
        return cancelledCount;
    }

    @Override
    public AppointmentConfigVO getConfig() {
        return new AppointmentConfigVO(
                appointmentProperties.getEffectiveUnpaidTimeoutMinutes(),
                appointmentProperties.getTitleDefaultFeeMap(),
                appointmentProperties.getEffectiveFallbackFee());
    }

    private BigDecimal resolveDoctorFee(Doctor doctor) {
        if (doctor != null && doctor.getConsultationFee() != null
                && doctor.getConsultationFee().compareTo(BigDecimal.ZERO) >= 0) {
            return doctor.getConsultationFee().setScale(2, RoundingMode.HALF_UP);
        }
        return appointmentProperties.resolveDefaultFeeByTitle(doctor == null ? null : doctor.getTitle());
    }

    private PayMethod resolvePayMethodForPayment(String rawPayMethod) {
        if (rawPayMethod == null || rawPayMethod.isBlank()) {
            return PayMethod.WECHAT;
        }
        PayMethod method = PayMethod.fromCode(rawPayMethod)
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "不支持的支付方式"));
        if (!PayMethod.isSelectableForPay(method)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择有效的在线支付方式");
        }
        return method;
    }

    private String generateTradeNo(LocalDateTime now) {
        int rand = ThreadLocalRandom.current().nextInt(10000);
        return "SM" + now.format(TRADE_NO_TIME_FMT) + String.format("%04d", rand);
    }

    private boolean doCancelIfExpired(Long appointmentId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || !AppointmentStatus.UNPAID.matches(appt.getStatus())) {
            delayQueueService.remove(appointmentId);
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        if (!isExpired(appt, now)) {
            LocalDateTime expireAt = resolvePayExpireTime(appt);
            if (expireAt != null) {
                delayQueueService.enqueue(appointmentId, expireAt);
            }
            return false;
        }
        // 原子条件更新：仅当仍为 UNPAID 才置为 CANCELLED，避免与 pay()/cancel() 并发冲突
        int rows = appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                .eq(Appointment::getId, appointmentId)
                .eq(Appointment::getStatus, AppointmentStatus.UNPAID.getCode())
                .set(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                .set(Appointment::getCancelReason, "超过支付时限，系统自动取消")
                .set(Appointment::getUpdateTime, now));
        if (rows == 0) {
            delayQueueService.remove(appointmentId);
            return false;
        }
        releaseScheduleSlot(appt);
        delayQueueService.remove(appointmentId);
        realtimeNotificationService.notifyDoctorAppointmentCancelled(appt);
        log.info("Auto-cancelled expired unpaid appointment | appointmentId={} | scheduleId={}",
                appointmentId, appt.getScheduleId());
        return true;
    }

    private void releaseScheduleSlot(Appointment appt) {
        if (appt.getScheduleId() != null) {
            scheduleMapper.update(null, new LambdaUpdateWrapper<Schedule>()
                    .eq(Schedule::getId, appt.getScheduleId())
                    .gt(Schedule::getReservedCount, 0)
                    .setSql("reserved_count = reserved_count - 1, update_time = NOW()"));
            appointmentStockService.releaseAfterCommit(
                    appt.getScheduleId(),
                    appt.getPatientId(),
                    () -> scheduleCacheService.evict(appt.getDoctorId(), appt.getAppointmentDate()));
        }
    }

    private LocalDateTime resolvePayExpireTime(Appointment appt) {
        if (appt == null || !AppointmentStatus.UNPAID.matches(appt.getStatus()) || appt.getCreateTime() == null) {
            return null;
        }
        return appt.getCreateTime().plusMinutes(appointmentProperties.getEffectiveUnpaidTimeoutMinutes());
    }

    private boolean isExpired(Appointment appt, LocalDateTime now) {
        LocalDateTime expireAt = resolvePayExpireTime(appt);
        return expireAt != null && !expireAt.isAfter(now);
    }

    private void applyStatusFilter(LambdaQueryWrapper<Appointment> qw, String status) {
        if (status == null || status.isBlank()) return;
        List<String> list = java.util.Arrays.stream(status.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        if (list.size() == 1) {
            qw.eq(Appointment::getStatus, list.get(0));
        } else if (list.size() > 1) {
            qw.in(Appointment::getStatus, list);
        }
    }
}
