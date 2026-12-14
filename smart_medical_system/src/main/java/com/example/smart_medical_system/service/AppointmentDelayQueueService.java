package com.example.smart_medical_system.service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 未支付预约单 Redis ZSet 延时队列服务。
 * <ul>
 *     <li>下单提交后入队（score = 过期时间戳毫秒）；</li>
 *     <li>支付或主动取消后及时移出队列；</li>
 *     <li>定时任务通过 Lua 脚本原子拉取并弹出到期预约 ID，Redis 故障时自动降级由数据库兜底扫描接管。</li>
 * </ul>
 */
public interface AppointmentDelayQueueService {

    void enqueue(Long appointmentId, LocalDateTime expireAt);

    void remove(Long appointmentId);

    List<Long> pollExpired(int batchSize);
}
