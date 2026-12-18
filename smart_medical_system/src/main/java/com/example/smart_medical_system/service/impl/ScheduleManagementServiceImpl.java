package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.AdminScheduleRequest;
import com.example.smart_medical_system.dto.ScheduleImpactVO;
import com.example.smart_medical_system.dto.ScheduleUpdateResultVO;
import com.example.smart_medical_system.entity.Appointment;
import com.example.smart_medical_system.entity.Schedule;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.PeriodEnum;
import com.example.smart_medical_system.enums.RefundStatus;
import com.example.smart_medical_system.mapper.AppointmentMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.ScheduleMapper;
import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentStockService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.service.ScheduleCacheService;
import com.example.smart_medical_system.service.ScheduleManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleManagementServiceImpl implements ScheduleManagementService {

    private static final int MAX_REASON_LENGTH = 180;

    private final ScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final AppointmentMapper appointmentMapper;
    private final ScheduleCacheService scheduleCacheService;
    private final AppointmentStockService appointmentStockService;
    private final AppointmentDelayQueueService delayQueueService;
    private final RealtimeNotificationService realtimeNotificationService;

    @Override
    public ScheduleImpactVO getSuspendImpact(Long scheduleId, Long requiredDoctorId) {
        Schedule schedule = requireOwnedSchedule(scheduleId, requiredDoctorId, "无权限查看其他医生的排班");
        List<Appointment> activeList = queryActiveAppointments(scheduleId);

        int unpaidCount = 0;
        int paidCount = 0;
        int refundableCount = 0;
        int inProgressCount = 0;
        int completedCount = 0;

        for (Appointment appt : activeList) {
            String status = appt.getStatus();
            if (AppointmentStatus.UNPAID.matches(status)) {
                unpaidCount++;
            } else if (AppointmentStatus.PAID.matches(status)) {
                paidCount++;
                if (isRefundable(appt)) {
                    refundableCount++;
                }
            } else if (AppointmentStatus.IN_PROGRESS.matches(status)) {
                inProgressCount++;
            } else if (AppointmentStatus.COMPLETED.matches(status)) {
                completedCount++;
            }
        }

        boolean canSuspend = true;
        String blockReason = null;
        if (isPastSchedule(schedule)) {
            canSuspend = false;
            blockReason = "已过期的历史排班不可停诊";
        } else if (Integer.valueOf(0).equals(schedule.getStatus())) {
            canSuspend = false;
            blockReason = "该排班当前已处于停诊状态";
        } else if (inProgressCount > 0) {
            canSuspend = false;
            blockReason = "该排班存在 " + inProgressCount + " 条正在就诊中的预约，暂无法停诊";
        }

        return new ScheduleImpactVO(
                scheduleId,
                unpaidCount,
                paidCount,
                refundableCount,
                inProgressCount,
                completedCount,
                canSuspend,
                blockReason
        );
    }

    @Override
    @Transactional
    public ScheduleUpdateResultVO updateSchedule(Long scheduleId,
                                                 AdminScheduleRequest req,
                                                 Long requiredDoctorId,
                                                 boolean notifyDoctorOnAdminChange) {
        Schedule before = requireOwnedSchedule(scheduleId, requiredDoctorId, "无权限修改其他医生的排班");
        if (req == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "修改内容不能为空");
        }
        if (isPastSchedule(before)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已过期的历史排班不可编辑或变更状态");
        }

        Long targetDoctorId = requiredDoctorId != null
                ? before.getDoctorId()
                : (req.getDoctorId() != null ? req.getDoctorId() : before.getDoctorId());
        LocalDate targetDate = req.getScheduleDate() != null ? req.getScheduleDate() : before.getScheduleDate();
        String targetPeriod = req.getPeriod() != null ? req.getPeriod().trim().toUpperCase() : before.getPeriod();
        Integer targetStatus = req.getStatus() != null ? req.getStatus() : before.getStatus();

        if (!PeriodEnum.isValid(targetPeriod)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "排班时段仅支持 AM 或 PM");
        }
        if (targetStatus == null || (targetStatus != 0 && targetStatus != 1)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "排班状态无效");
        }

        Integer targetMaxPatients = req.getMaxPatients();
        if (targetMaxPatients != null && (targetMaxPatients < 1 || targetMaxPatients > 500)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "最大接诊人数需在 1~500 之间");
        }

        boolean keyChanged = !Objects.equals(targetDoctorId, before.getDoctorId())
                || !Objects.equals(targetDate, before.getScheduleDate())
                || !Objects.equals(targetPeriod, before.getPeriod());

        boolean activeAppointmentsExist = hasActiveAppointments(before);
        if (keyChanged) {
            if (activeAppointmentsExist) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "该排班存在有效预约记录，禁止修改医生、日期或时段，仅可调整号源上限或执行停诊"
                );
            }
            if (!Objects.equals(targetDate, before.getScheduleDate()) && targetDate.isBefore(LocalDate.now())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "排班日期不能修改为过去日期");
            }
            if (!Objects.equals(targetDoctorId, before.getDoctorId())) {
                if (doctorMapper.selectById(targetDoctorId) == null) {
                    throw new BusinessException(ErrorCode.DOCTOR_NOT_FOUND);
                }
            }
            Long dup = scheduleMapper.selectCount(new LambdaQueryWrapper<Schedule>()
                    .eq(Schedule::getDoctorId, targetDoctorId)
                    .eq(Schedule::getScheduleDate, targetDate)
                    .eq(Schedule::getPeriod, targetPeriod)
                    .ne(Schedule::getId, scheduleId));
            if (dup != null && dup > 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "目标医生在该日期时段已存在排班");
            }
        }

        boolean isSuspending = Integer.valueOf(1).equals(before.getStatus()) && Integer.valueOf(0).equals(targetStatus);
        boolean isResuming = Integer.valueOf(0).equals(before.getStatus()) && Integer.valueOf(1).equals(targetStatus);

        int beforeReserved = before.getReservedCount() == null ? 0 : before.getReservedCount();
        if (!isSuspending && targetMaxPatients != null && targetMaxPatients < beforeReserved) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "最大接诊人数不能小于当前已预约人数（" + beforeReserved + "）"
            );
        }

        if (isSuspending) {
            Long inProgressCount = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                    .eq(Appointment::getScheduleId, scheduleId)
                    .eq(Appointment::getStatus, AppointmentStatus.IN_PROGRESS.getCode()));
            if (inProgressCount != null && inProgressCount > 0) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "该排班存在 " + inProgressCount + " 条正在就诊中的预约，暂无法停诊，请等待问诊结束后再操作"
                );
            }
        }

        // 先更新排班主表（停诊时立刻将 status 置 0 并获取行锁，阻断并发新挂号）
        Schedule updated = new Schedule();
        updated.setId(scheduleId);
        updated.setDoctorId(targetDoctorId);
        updated.setScheduleDate(targetDate);
        updated.setPeriod(targetPeriod);
        if (targetMaxPatients != null) {
            updated.setMaxPatients(targetMaxPatients);
        }
        updated.setStatus(targetStatus);
        scheduleMapper.updateById(updated);

        Schedule snapshot = buildSnapshot(before, updated);
        int cancelledCount = 0;
        int refundedCount = 0;
        int keptCompletedCount = 0;
        String suspendReason = normalizeReason(req.getSuspendReason());
        List<CancelledNotice> patientNotices = new ArrayList<>();

        if (isSuspending) {
            LocalDateTime now = LocalDateTime.now();
            List<Appointment> candidates = queryActiveAppointments(scheduleId);
            for (Appointment appt : candidates) {
                if (AppointmentStatus.IN_PROGRESS.matches(appt.getStatus())) {
                    throw new BusinessException(
                            ErrorCode.BAD_REQUEST,
                            "该排班存在正在就诊中的预约，暂无法停诊，请等待问诊结束后再操作"
                    );
                }
                if (AppointmentStatus.COMPLETED.matches(appt.getStatus())) {
                    keptCompletedCount++;
                    continue;
                }
                if (!AppointmentStatus.isCancellable(appt.getStatus())) {
                    continue;
                }
                CancelOutcome outcome = cancelAppointmentForSuspension(appt, suspendReason, now);
                if (outcome.cancelled) {
                    cancelledCount++;
                    if (outcome.refunded) {
                        refundedCount++;
                    }
                    delayQueueService.remove(appt.getId());
                    patientNotices.add(new CancelledNotice(appt, outcome.refunded));
                }
            }

            if (targetMaxPatients != null && targetMaxPatients < keptCompletedCount) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "最大接诊人数不能小于已完成就诊人数（" + keptCompletedCount + "）"
                );
            }

            if (beforeReserved != keptCompletedCount) {
                scheduleMapper.update(null, new LambdaUpdateWrapper<Schedule>()
                        .eq(Schedule::getId, scheduleId)
                        .set(Schedule::getReservedCount, keptCompletedCount)
                        .set(Schedule::getUpdateTime, now));
            }
            snapshot.setReservedCount(keptCompletedCount);
        }

        List<Schedule> affected = new ArrayList<>(2);
        affected.add(before);
        affected.add(snapshot);
        scheduleCacheService.evictBatch(affected);
        appointmentStockService.syncAfterCommit(scheduleId);

        if (isSuspending) {
            for (CancelledNotice notice : patientNotices) {
                realtimeNotificationService.notifyPatientScheduleSuspended(
                        notice.appointment, suspendReason, notice.refunded);
            }
            if (notifyDoctorOnAdminChange) {
                realtimeNotificationService.notifyDoctorScheduleSuspended(
                        snapshot, cancelledCount, refundedCount, suspendReason);
            }
            log.info("Schedule suspended | scheduleId={} | doctorId={} | cancelled={} | refunded={} | keptCompleted={}",
                    scheduleId, snapshot.getDoctorId(), cancelledCount, refundedCount, keptCompletedCount);
        } else if (notifyDoctorOnAdminChange) {
            String summary = buildUpdateSummary(before, snapshot, isResuming);
            if (summary != null) {
                realtimeNotificationService.notifyDoctorScheduleUpdated(snapshot, summary);
            }
        }

        return new ScheduleUpdateResultVO(
                scheduleId,
                targetStatus,
                cancelledCount,
                refundedCount,
                keptCompletedCount
        );
    }

    @Override
    @Transactional
    public void deleteSchedule(Long scheduleId, Long requiredDoctorId) {
        Schedule schedule = requireOwnedSchedule(scheduleId, requiredDoctorId, "无权限删除其他医生的排班");
        if (hasActiveAppointments(schedule)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班存在有效预约记录，无法删除");
        }
        if (!detachCancelledAndDeleteSchedule(scheduleId)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该排班存在有效预约记录，无法删除");
        }
        scheduleCacheService.evict(schedule.getDoctorId(), schedule.getScheduleDate());
        appointmentStockService.evictAfterCommit(scheduleId);
    }

    private CancelOutcome cancelAppointmentForSuspension(Appointment appt, String suspendReason, LocalDateTime now) {
        Appointment current = appt;
        if (AppointmentStatus.UNPAID.matches(current.getStatus())) {
            String cancelReason = buildCancelReason(suspendReason, false);
            int rows = appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                    .eq(Appointment::getId, current.getId())
                    .eq(Appointment::getStatus, AppointmentStatus.UNPAID.getCode())
                    .set(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                    .set(Appointment::getRefundStatus, RefundStatus.NONE.getCode())
                    .set(Appointment::getCancelReason, cancelReason)
                    .set(Appointment::getUpdateTime, now));
            if (rows > 0) {
                return new CancelOutcome(true, false);
            }
            current = appointmentMapper.selectById(current.getId());
            if (current == null || AppointmentStatus.CANCELLED.matches(current.getStatus())) {
                return new CancelOutcome(false, false);
            }
            if (AppointmentStatus.IN_PROGRESS.matches(current.getStatus())) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "停诊过程中检测到预约已开始接诊，暂无法停诊，请刷新后重试"
                );
            }
        }

        if (AppointmentStatus.PAID.matches(current.getStatus())) {
            boolean needRefund = isRefundable(current);
            String cancelReason = buildCancelReason(suspendReason, needRefund);
            LambdaUpdateWrapper<Appointment> updateWrapper = new LambdaUpdateWrapper<Appointment>()
                    .eq(Appointment::getId, current.getId())
                    .eq(Appointment::getStatus, AppointmentStatus.PAID.getCode())
                    .set(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                    .set(Appointment::getRefundStatus, needRefund ? RefundStatus.REFUNDED.getCode() : RefundStatus.NONE.getCode())
                    .set(Appointment::getCancelReason, cancelReason)
                    .set(Appointment::getUpdateTime, now);
            if (needRefund) {
                updateWrapper.set(Appointment::getRefundTime, now);
            }
            int rows = appointmentMapper.update(null, updateWrapper);
            if (rows > 0) {
                return new CancelOutcome(true, needRefund);
            }
            Appointment latest = appointmentMapper.selectById(current.getId());
            if (latest != null && AppointmentStatus.IN_PROGRESS.matches(latest.getStatus())) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "停诊过程中检测到预约已开始接诊，暂无法停诊，请刷新后重试"
                );
            }
        }

        return new CancelOutcome(false, false);
    }

    private Schedule requireOwnedSchedule(Long scheduleId, Long requiredDoctorId, String forbiddenMsg) {
        Schedule schedule = scheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "排班记录不存在");
        }
        if (requiredDoctorId != null && !Objects.equals(schedule.getDoctorId(), requiredDoctorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, forbiddenMsg);
        }
        return schedule;
    }

    private List<Appointment> queryActiveAppointments(Long scheduleId) {
        List<Appointment> list = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getScheduleId, scheduleId)
                .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode()));
        return list == null ? Collections.emptyList() : list;
    }

    private boolean hasActiveAppointments(Schedule schedule) {
        if (schedule.getReservedCount() != null && schedule.getReservedCount() > 0) {
            return true;
        }
        Long activeCount = appointmentMapper.selectCount(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getScheduleId, schedule.getId())
                        .ne(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode()));
        return activeCount != null && activeCount > 0;
    }

    private boolean detachCancelledAndDeleteSchedule(Long scheduleId) {
        appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                .eq(Appointment::getScheduleId, scheduleId)
                .eq(Appointment::getStatus, AppointmentStatus.CANCELLED.getCode())
                .set(Appointment::getScheduleId, null));
        int deleted = scheduleMapper.delete(new LambdaQueryWrapper<Schedule>()
                .eq(Schedule::getId, scheduleId)
                .and(w -> w.eq(Schedule::getReservedCount, 0).or().isNull(Schedule::getReservedCount)));
        return deleted > 0;
    }

    private boolean isPastSchedule(Schedule schedule) {
        return schedule != null
                && schedule.getScheduleDate() != null
                && schedule.getScheduleDate().isBefore(LocalDate.now());
    }

    private boolean isRefundable(Appointment appt) {
        return appt != null && appt.getFee() != null && appt.getFee().compareTo(BigDecimal.ZERO) > 0;
    }

    private String normalizeReason(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_REASON_LENGTH ? trimmed.substring(0, MAX_REASON_LENGTH) : trimmed;
    }

    private String buildCancelReason(String customReason, boolean refunded) {
        if (customReason != null && !customReason.isBlank()) {
            return refunded
                    ? "排班停诊（" + customReason + "），系统已自动取消并原路退款"
                    : "排班停诊（" + customReason + "），系统已自动取消预约";
        }
        return refunded
                ? "排班已停诊，系统已自动取消预约并原路退款"
                : "排班已停诊，系统已自动取消预约";
    }

    private Schedule buildSnapshot(Schedule before, Schedule updated) {
        Schedule snapshot = new Schedule();
        snapshot.setId(before.getId());
        snapshot.setDoctorId(updated.getDoctorId() != null ? updated.getDoctorId() : before.getDoctorId());
        snapshot.setScheduleDate(updated.getScheduleDate() != null ? updated.getScheduleDate() : before.getScheduleDate());
        snapshot.setPeriod(updated.getPeriod() != null ? updated.getPeriod() : before.getPeriod());
        snapshot.setMaxPatients(updated.getMaxPatients() != null ? updated.getMaxPatients() : before.getMaxPatients());
        snapshot.setReservedCount(before.getReservedCount());
        snapshot.setStatus(updated.getStatus() != null ? updated.getStatus() : before.getStatus());
        return snapshot;
    }

    private String buildUpdateSummary(Schedule before, Schedule after, boolean isResuming) {
        List<String> changes = new ArrayList<>();
        if (isResuming) {
            changes.add("已恢复出诊");
        }
        if (!Objects.equals(before.getMaxPatients(), after.getMaxPatients())) {
            changes.add("总号源调整为 " + after.getMaxPatients() + " 人");
        }
        if (!Objects.equals(before.getScheduleDate(), after.getScheduleDate())
                || !Objects.equals(before.getPeriod(), after.getPeriod())) {
            changes.add("出诊时间调整为 " + after.getScheduleDate() + " " + PeriodEnum.formatLabel(after.getPeriod()));
        }
        if (changes.isEmpty()) {
            return null;
        }
        return String.join("，", changes);
    }

    private record CancelOutcome(boolean cancelled, boolean refunded) {}

    private record CancelledNotice(Appointment appointment, boolean refunded) {}
}
