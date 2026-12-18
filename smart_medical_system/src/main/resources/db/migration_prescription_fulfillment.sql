-- ============================================================
-- 增量迁移脚本：药品库存/上下架、处方计价快照与处方结算/发药单
-- 执行方式：USE smart_medical; source migration_prescription_fulfillment.sql;
-- ============================================================

USE smart_medical;

ALTER TABLE medicine
    ADD COLUMN stock INT NOT NULL DEFAULT 100 COMMENT '库存数量（盒/瓶/支）' AFTER reference_price,
    ADD COLUMN status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：0-下架 1-上架' AFTER stock;

ALTER TABLE prescription
    ADD COLUMN quantity INT NOT NULL DEFAULT 1 COMMENT '开药数量（盒/瓶/支）' AFTER days,
    ADD COLUMN unit_price DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '开方单价快照（元）' AFTER quantity,
    ADD COLUMN subtotal DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '小计金额（元，单价×数量）' AFTER unit_price,
    ADD COLUMN update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间' AFTER create_time;

UPDATE prescription p
LEFT JOIN medicine m ON p.medicine_id = m.id
SET p.quantity = COALESCE(p.quantity, 1),
    p.unit_price = COALESCE(m.reference_price, 0.00),
    p.subtotal = ROUND(COALESCE(m.reference_price, 0.00) * COALESCE(p.quantity, 1), 2);

CREATE TABLE IF NOT EXISTS prescription_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '处方单ID',
    record_id BIGINT NOT NULL COMMENT '病历ID',
    appointment_id BIGINT NOT NULL COMMENT '预约ID',
    patient_id BIGINT NOT NULL COMMENT '患者ID',
    doctor_id BIGINT NOT NULL COMMENT '医生ID',
    total_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '处方总金额（元）',
    status VARCHAR(20) NOT NULL DEFAULT 'UNPAID' COMMENT '状态：UNPAID-待缴费 PAID-已缴费待取药 DISPENSED-已发药',
    pay_method VARCHAR(20) COMMENT '支付方式：WECHAT-微信支付 ALIPAY-支付宝 MEDICAL_INSURANCE-医保个人账户 FREE-免支付',
    pay_trade_no VARCHAR(64) COMMENT '模拟支付交易流水号',
    pay_time DATETIME COMMENT '支付时间',
    refund_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE-未退款 REFUNDED-已退款',
    refund_time DATETIME COMMENT '退款时间',
    pickup_code VARCHAR(32) COMMENT '取药核销码（缴费后生成）',
    dispense_time DATETIME COMMENT '发药时间',
    dispensed_by BIGINT COMMENT '发药操作管理员ID',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    UNIQUE KEY uk_prescription_order_record (record_id),
    UNIQUE KEY uk_prescription_order_pickup_code (pickup_code),
    KEY idx_prescription_order_status (status),
    KEY idx_prescription_order_patient (patient_id),
    FOREIGN KEY (record_id) REFERENCES medical_record(id),
    FOREIGN KEY (appointment_id) REFERENCES appointment(id),
    FOREIGN KEY (patient_id) REFERENCES patient(id),
    FOREIGN KEY (doctor_id) REFERENCES doctor(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='处方结算与发药单表';

-- 为已有处方明细的历史病历补齐待缴费处方单
INSERT INTO prescription_order (record_id, appointment_id, patient_id, doctor_id, total_amount, status)
SELECT
    mr.id,
    mr.appointment_id,
    mr.patient_id,
    mr.doctor_id,
    COALESCE(SUM(p.subtotal), 0.00),
    'UNPAID'
FROM medical_record mr
INNER JOIN prescription p ON p.record_id = mr.id
LEFT JOIN prescription_order po ON po.record_id = mr.id
WHERE po.id IS NULL
GROUP BY mr.id, mr.appointment_id, mr.patient_id, mr.doctor_id;
