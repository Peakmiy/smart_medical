-- ============================================================
-- 增量迁移脚本：为预约表补充 cancel_reason 字段，记录取消/停诊原因
-- 执行方式：USE smart_medical; source migration_schedule_cancel_reason.sql;
-- ============================================================

USE smart_medical;

ALTER TABLE appointment
    ADD COLUMN cancel_reason VARCHAR(255)
        COMMENT '取消原因（如患者主动取消、超时未支付、排班停诊等）'
        AFTER refund_time;
