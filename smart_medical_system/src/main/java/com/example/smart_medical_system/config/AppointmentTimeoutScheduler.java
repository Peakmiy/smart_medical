package com.example.smart_medical_system.config;

import com.example.smart_medical_system.service.AppointmentDelayQueueService;
import com.example.smart_medical_system.service.AppointmentService;
import com.example.smart_medical_system.service.AppointmentStockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 未支付预约单超时释放调度器：
 * <ol>
 *     <li>高频消费 Redis ZSet 延时队列，实现秒级自动关单与号源释放；</li>
 *     <li>低频扫描 MySQL 数据库兜底，防止 Redis 宕机或重启导致个别订单遗漏。</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentTimeoutScheduler {

    private static final int POLL_BATCH_SIZE = 50;

    private final AppointmentDelayQueueService delayQueueService;
    private final AppointmentService appointmentService;
    private final AppointmentStockService appointmentStockService;

    @Scheduled(fixedDelayString = "${appointment.delay-poll-interval-ms:5000}")
    public void processRedisDelayQueue() {
        List<Long> expiredIds = delayQueueService.pollExpired(POLL_BATCH_SIZE);
        if (expiredIds.isEmpty()) {
            return;
        }
        int cancelled = 0;
        for (Long appointmentId : expiredIds) {
            try {
                if (appointmentService.cancelIfExpired(appointmentId)) {
                    cancelled++;
                }
            } catch (Exception e) {
                log.error("Failed to cancel expired appointment from delay queue | appointmentId={}", appointmentId, e);
            }
        }
        if (cancelled > 0) {
            log.info("Delay queue auto-cancelled {} expired unpaid appointment(s)", cancelled);
        }
    }

    @Scheduled(
            initialDelay = 15000,
            fixedDelayString = "${appointment.db-fallback-interval-ms:60000}"
    )
    public void sweepExpiredAppointmentsInDatabase() {
        try {
            int cancelled = appointmentService.cancelExpiredInDatabase();
            if (cancelled > 0) {
                log.info("DB fallback sweep auto-cancelled {} expired unpaid appointment(s)", cancelled);
            }
        } catch (Exception e) {
            log.error("DB fallback sweep for expired appointments failed", e);
        }
    }

    @Scheduled(
            initialDelay = 60000,
            fixedDelayString = "${appointment.stock-reconcile-interval-ms:300000}"
    )
    public void reconcileAppointmentStockCache() {
        try {
            int fixed = appointmentStockService.reconcileLoadedSchedules();
            if (fixed > 0) {
                log.warn("Reconciled {} drifted schedule stock cache(s) from DB", fixed);
            }
        } catch (Exception e) {
            log.error("Schedule stock reconciliation failed", e);
        }
    }
}
