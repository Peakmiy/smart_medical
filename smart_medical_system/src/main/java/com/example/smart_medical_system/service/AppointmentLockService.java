package com.example.smart_medical_system.service;

/**
 * 挂号防并发重复提交的 Redis 分布式短锁服务。
 * <ul>
 *     <li>锁粒度：{@code lock:appt:create:{patientId}:{scheduleId}}，不阻塞其他患者并发抢号；</li>
 *     <li>解锁通过 {@code lua/release_lock.lua} 校验 token 后原子删除，避免误删他人锁；</li>
 *     <li>Redis 不可用时降级放行，由数据库唯一索引兜底保证一致性。</li>
 * </ul>
 */
public interface AppointmentLockService {

    LockHandle tryLockCreate(Long patientId, Long scheduleId);

    void unlock(LockHandle handle);

    record LockHandle(boolean acquired, String key, String token) {
        public static LockHandle acquired(String key, String token) {
            return new LockHandle(true, key, token);
        }

        public static LockHandle degraded() {
            return new LockHandle(true, null, null);
        }

        public static LockHandle busy() {
            return new LockHandle(false, null, null);
        }
    }
}
