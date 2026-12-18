-- ============================================================
-- 增量迁移脚本：为已有数据库补充医生挂号费、预约费用快照与支付/退款字段
-- 执行方式：USE smart_medical; source migration_consultation_fee.sql;
-- ============================================================

USE smart_medical;

ALTER TABLE doctor
    ADD COLUMN consultation_fee DECIMAL(10,2) NOT NULL DEFAULT 15.00
        COMMENT '挂号费（元），默认按职称分级：主任医师50/副主任医师30/主治医师15'
        AFTER title;

UPDATE doctor
SET consultation_fee = CASE title
    WHEN '主任医师'   THEN 50.00
    WHEN '副主任医师' THEN 30.00
    ELSE 15.00
END;

ALTER TABLE appointment
    ADD COLUMN fee DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '挂号费快照（元，下单时固化）' AFTER status,
    ADD COLUMN pay_method VARCHAR(20) COMMENT '支付方式：WECHAT-微信支付 ALIPAY-支付宝 MEDICAL_INSURANCE-医保个人账户 FREE-免支付义诊' AFTER fee,
    ADD COLUMN pay_trade_no VARCHAR(64) COMMENT '模拟支付交易流水号' AFTER pay_method,
    ADD COLUMN refund_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE-未退款 REFUNDED-已退款' AFTER pay_trade_no,
    ADD COLUMN refund_time DATETIME COMMENT '退款时间' AFTER refund_status;

UPDATE appointment a
INNER JOIN doctor d ON a.doctor_id = d.id
SET a.fee = COALESCE(d.consultation_fee, 15.00),
    a.pay_method = CASE
        WHEN a.pay_time IS NULL THEN NULL
        WHEN COALESCE(d.consultation_fee, 15.00) = 0 THEN 'FREE'
        ELSE 'WECHAT'
    END,
    a.pay_trade_no = CASE
        WHEN a.pay_time IS NULL THEN NULL
        ELSE CONCAT('SM', DATE_FORMAT(a.pay_time, '%Y%m%d%H%i%s'), LPAD(a.id, 4, '0'))
    END,
    a.refund_status = CASE
        WHEN a.status = 'CANCELLED' AND a.pay_time IS NOT NULL AND COALESCE(d.consultation_fee, 15.00) > 0 THEN 'REFUNDED'
        ELSE 'NONE'
    END,
    a.refund_time = CASE
        WHEN a.status = 'CANCELLED' AND a.pay_time IS NOT NULL AND COALESCE(d.consultation_fee, 15.00) > 0 THEN a.update_time
        ELSE NULL
    END;
