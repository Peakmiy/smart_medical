package com.example.smart_medical_system.service;

import java.util.Collection;

/**
 * 挂号号源 Redis + Lua 原子预扣与库存同步服务。
 * <ul>
 *     <li>通过 {@code appt:stock:{scheduleId}} 与 {@code appt:booked:{scheduleId}} 二合一 Lua 脚本原子拦截售罄与重复挂号；</li>
 *     <li>冷排班首次抢号时加短互斥锁懒加载回源预热（先同步有效已预约集合再写入库存）；</li>
 *     <li>Redis 不可用或开关关闭时返回 {@link PreDeductStatus#DEGRADED}，由调用方自动降级回 DB 原有链路。</li>
 * </ul>
 */
public interface AppointmentStockService {

    enum PreDeductStatus {
        SUCCESS,
        OUT_OF_STOCK,
        ALREADY_BOOKED,
        DEGRADED
    }

    /**
     * 尝试通过 Redis + Lua 原子预扣 1 个号源并记录患者占用。
     */
    PreDeductStatus tryPreDeduct(Long patientId, Long scheduleId);

    /**
     * 立即回补 Redis 预扣号源（用于同步落库失败补偿）。
     *
     * @param scheduleId   排班 ID
     * @param patientId    患者 ID
     * @param removeBooked 是否将患者从已预约集合移除（DB 唯一键冲突时应为 false）
     * @return true 表示 Redis 库存 key 存在并已回补；false 表示未加载或 Redis 异常
     */
    boolean rollbackStock(Long scheduleId, Long patientId, boolean removeBooked);

    /**
     * 事务提交后回补 Redis 号源（用于患者取消、超时自动释放）；
     * 若对应排班未在 Redis 中（冷排班）或回补失败，则执行 {@code onColdOrFailed} 回调（如失效静态排班缓存）。
     */
    void releaseAfterCommit(Long scheduleId, Long patientId, Runnable onColdOrFailed);

    /**
     * 以数据库为准同步单个排班的 Redis 库存与已预约集合（若排班不存在、已停诊或已过期则删除对应缓存）。
     *
     * @return true 表示已同步写入有效库存；false 表示排班不可用已清理缓存或跳过
     */
    boolean syncSchedule(Long scheduleId);

    /**
     * 事务提交后以数据库为准同步单个排班库存。
     */
    void syncAfterCommit(Long scheduleId);

    /**
     * 事务提交后失效单个排班的 Redis 库存与已预约集合。
     */
    void evictAfterCommit(Long scheduleId);

    /**
     * 事务提交后批量失效排班的 Redis 库存与已预约集合。
     */
    void evictBatchAfterCommit(Collection<Long> scheduleIds);

    /**
     * 定时对账：扫描已加载到 Redis 的近期有效排班，发现与数据库余号不一致时自动校准。
     *
     * @return 本次修正的排班数量
     */
    int reconcileLoadedSchedules();

    /**
     * 管理员手动全量预热/校准所有近期有效排班（今天及以后且未停诊）。
     *
     * @return 本次同步的排班数量
     */
    int syncAllActiveSchedules();
}
