package com.example.smart_medical_system.service;

import com.example.smart_medical_system.entity.Schedule;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;

/**
 * 公共排班与余号统一 Redis 缓存服务（Cache-Aside + 事务提交后精准失效）。
 * <ul>
 *     <li>按日缓存 {@code schedule:date:{yyyy-MM-dd}}：供 AI 实时号源查询、医生近期余号复用；</li>
 *     <li>按医生月缓存 {@code schedule:doctor:{doctorId}:{yyyy-MM}}：供患者挂号页查询医生排班；</li>
 *     <li>内置轻量防护：空列表短 TTL（防穿透）、随机 TTL 抖动（防雪崩）、Redis 异常降级直查 MySQL。</li>
 * </ul>
 */
public interface ScheduleCacheService {

    /**
     * 按日期区间批量获取全院排班（先 Redis multiGet 批量读，仅对未命中日期回源 MySQL 并回填缓存）。
     */
    List<Schedule> getSchedulesByDateRange(LocalDate startDate, LocalDate endDate);

    /**
     * 获取指定医生某个月的排班列表（优先读 Redis，未命中或 Redis 异常时回源数据库并回填缓存）。
     */
    List<Schedule> getDoctorMonthSchedules(Long doctorId, YearMonth ym);

    /**
     * 精准失效单个排班对应的按日缓存与医生月缓存（事务内自动延迟至 afterCommit 执行）。
     */
    void evict(Long doctorId, LocalDate scheduleDate);

    /**
     * 批量失效指定医生多天排班对应的缓存（事务内自动延迟至 afterCommit 执行）。
     */
    void evictDatesForDoctor(Long doctorId, Collection<LocalDate> dates);

    /**
     * 批量失效多条排班记录对应的缓存（事务内自动延迟至 afterCommit 执行）。
     */
    void evictBatch(Collection<Schedule> schedules);
}
