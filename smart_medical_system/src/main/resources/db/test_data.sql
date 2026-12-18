-- ============================================================
-- 智慧医疗系统 — 测试数据脚本（动态日期版）
-- 为 schedule / appointment / consultation / chat_message
--      / medical_record / prescription 六张表插入示例数据
--
-- 前置条件：已执行 init.sql（18 个科室、54 名医生、15 名患者、40 种药品已就位）
-- 日期特性：全部排班与业务记录均基于 MySQL CURDATE() 动态生成，
--           无论何时重置或重复执行，排班均从当天起连续覆盖 14 天。
-- 执行方式：USE smart_medical; source test_data.sql;
-- ============================================================

SET NAMES utf8mb4;

USE smart_medical;

-- ============================================================
-- 0. 清空旧测试数据（按外键反序，可重复执行）
-- ============================================================
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE chat_message;
TRUNCATE TABLE prescription;
TRUNCATE TABLE medical_record;
TRUNCATE TABLE consultation;
TRUNCATE TABLE appointment;
TRUNCATE TABLE schedule;
SET FOREIGN_KEY_CHECKS = 1;


-- ============================================================
-- 1. 排班表 schedule（基于 CURDATE() 动态生成未来 14 天拟真轮班）
--    轮班规则（每科室 3 名医生，slot = MOD(doctor.id - 1, 3)）：
--      - phase = MOD(day_offset + slot, 3)
--      - phase = 0：全天出诊（AM + PM）
--      - phase = 1：主任医师出诊上午（AM），副主任/主治医师全天出诊（AM + PM）
--      - phase = 2：轮休不出诊
--    效果保证：
--      1) 每个科室每天上午、下午均至少有 1~2 名医生坐诊，无空窗期
--      2) 每位医生 14 天内出诊 9~10 天（15~18 个半天时段），贴近真实医院排班
--      3) 号源按职称分级：主任医师 15 / 副主任医师 20 / 主治医师 25
-- ============================================================
INSERT INTO schedule (doctor_id, schedule_date, period, max_patients, reserved_count, status)
SELECT
    d.id AS doctor_id,
    DATE_ADD(CURDATE(), INTERVAL days.n DAY) AS schedule_date,
    periods.period,
    CASE d.title
        WHEN '主任医师'   THEN 15
        WHEN '副主任医师' THEN 20
        ELSE 25
    END AS max_patients,
    0 AS reserved_count,
    1 AS status
FROM doctor d
CROSS JOIN (
    SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
    UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7
    UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10 UNION ALL SELECT 11
    UNION ALL SELECT 12 UNION ALL SELECT 13
) AS days
CROSS JOIN (
    SELECT 'AM' AS period UNION ALL SELECT 'PM'
) AS periods
WHERE d.status = 1
  AND (
      MOD(days.n + MOD(d.id - 1, 3), 3) = 0
      OR (
          MOD(days.n + MOD(d.id - 1, 3), 3) = 1
          AND (d.title <> '主任医师' OR periods.period = 'AM')
      )
  )
ORDER BY schedule_date ASC, periods.period ASC, d.id ASC;

-- 点缀 4 条未来“已停诊”排班（演示前端停诊状态，均避开测试预约且本科室当日同半天仍有其他医生坐诊）
UPDATE schedule SET status = 0
WHERE (doctor_id = 7  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'PM')
   OR (doctor_id = 2  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 2 DAY) AND period = 'AM')
   OR (doctor_id = 24 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 5 DAY) AND period = 'PM')
   OR (doctor_id = 38 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM');

-- 点缀 3 条限号特需专家排班（max_patients = 3），配合下方 9 条真实 PAID 预约实现“真实满号”
UPDATE schedule SET max_patients = 3
WHERE (doctor_id = 1  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM')
   OR (doctor_id = 22 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM')
   OR (doctor_id = 31 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM');


-- ============================================================
-- 2. 预约表 appointment（33 条，动态分布于过去 5 天 ~ 未来 4 天）
--    覆盖全部 5 种状态：COMPLETED / IN_PROGRESS / PAID / UNPAID / CANCELLED
--    含 3 组限号专家真实满号预约（id 25~33），确保 schedule.reserved_count 与预约记录严格一致
-- ============================================================
INSERT INTO appointment (patient_id, doctor_id, schedule_id, appointment_date, period, status, create_time, pay_time, update_time) VALUES
-- 历史已完成（id 1~8，schedule_id 为 NULL，模拟过去 5 天内完成的门诊）
(1,  19, NULL, DATE_SUB(CURDATE(), INTERVAL 5 DAY), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 7 DAY), ' 11:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 7 DAY), ' 11:08:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:30:00')),
(2,  29, NULL, DATE_SUB(CURDATE(), INTERVAL 3 DAY), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 10:20:00')),
(5,  7,  NULL, DATE_SUB(CURDATE(), INTERVAL 4 DAY), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 6 DAY), ' 09:15:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 6 DAY), ' 09:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 10:15:00')),
(6,  5,  NULL, DATE_SUB(CURDATE(), INTERVAL 2 DAY), 'PM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 14:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 14:25:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:40:00')),
(7,  45, NULL, DATE_SUB(CURDATE(), INTERVAL 2 DAY), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 16:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 16:12:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:50:00')),
(8,  1,  NULL, DATE_SUB(CURDATE(), INTERVAL 1 DAY), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 08:40:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 08:45:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:55:00')),
(11, 38, NULL, DATE_SUB(CURDATE(), INTERVAL 1 DAY), 'PM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 19:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 19:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:25:00')),
(12, 42, NULL, DATE_SUB(CURDATE(), INTERVAL 3 DAY), 'PM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 13:30:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 13:35:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 16:10:00')),

-- 今日就诊（id 9~15，动态关联今日真实 schedule_id）
(3,  35, (SELECT id FROM schedule WHERE doctor_id = 35 AND schedule_date = CURDATE() AND period = 'PM' LIMIT 1),
    CURDATE(), 'PM', 'IN_PROGRESS',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:10:00'),
    CONCAT(CURDATE(), ' 14:30:00')),
(9,  11, (SELECT id FROM schedule WHERE doctor_id = 11 AND schedule_date = CURDATE() AND period = 'AM' LIMIT 1),
    CURDATE(), 'AM', 'IN_PROGRESS',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:25:00'),
    CONCAT(CURDATE(), ' 09:15:00')),
(10, 23, (SELECT id FROM schedule WHERE doctor_id = 23 AND schedule_date = CURDATE() AND period = 'PM' LIMIT 1),
    CURDATE(), 'PM', 'IN_PROGRESS',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 18:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 18:15:00'),
    CONCAT(CURDATE(), ' 14:10:00')),
(14, 13, (SELECT id FROM schedule WHERE doctor_id = 13 AND schedule_date = CURDATE() AND period = 'AM' LIMIT 1),
    CURDATE(), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:06:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:06:00')),
(15, 46, (SELECT id FROM schedule WHERE doctor_id = 46 AND schedule_date = CURDATE() AND period = 'PM' LIMIT 1),
    CURDATE(), 'PM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 11:30:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 11:35:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 11:35:00')),
(13, 50, (SELECT id FROM schedule WHERE doctor_id = 50 AND schedule_date = CURDATE() AND period = 'AM' LIMIT 1),
    CURDATE(), 'AM', 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:15:00'),
    CONCAT(CURDATE(), ' 10:40:00')),
(4,  52, (SELECT id FROM schedule WHERE doctor_id = 52 AND schedule_date = CURDATE() AND period = 'PM' LIMIT 1),
    CURDATE(), 'PM', 'UNPAID',
    NOW(),
    NULL,
    NOW()),

-- 未来预约（id 16~24，动态关联未来真实 schedule_id）
(1,  7,  (SELECT id FROM schedule WHERE doctor_id = 7  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:30:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00')),
(4,  22, (SELECT id FROM schedule WHERE doctor_id = 22 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 16:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 16:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 16:05:00')),
(6,  3,  (SELECT id FROM schedule WHERE doctor_id = 3  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'PM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'PM', 'PAID',
    CONCAT(CURDATE(), ' 08:50:00'),
    CONCAT(CURDATE(), ' 08:55:00'),
    CONCAT(CURDATE(), ' 08:55:00')),
(11, 33, (SELECT id FROM schedule WHERE doctor_id = 33 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'UNPAID',
    NOW(),
    NULL,
    NOW()),
(5,  5,  (SELECT id FROM schedule WHERE doctor_id = 5  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 2 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 2 DAY), 'AM', 'UNPAID',
    NOW(),
    NULL,
    NOW()),
(8,  26, (SELECT id FROM schedule WHERE doctor_id = 26 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 2 DAY) AND period = 'PM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 2 DAY), 'PM', 'PAID',
    CONCAT(CURDATE(), ' 10:05:00'),
    CONCAT(CURDATE(), ' 10:09:00'),
    CONCAT(CURDATE(), ' 10:09:00')),
(9,  17, (SELECT id FROM schedule WHERE doctor_id = 17 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 3 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 10:30:00'),
    CONCAT(CURDATE(), ' 10:36:00'),
    CONCAT(CURDATE(), ' 10:36:00')),
(7,  45, (SELECT id FROM schedule WHERE doctor_id = 45 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 2 DAY) AND period = 'PM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 2 DAY), 'PM', 'CANCELLED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 20:00:00'),
    NULL,
    CONCAT(CURDATE(), ' 08:30:00')),
(12, 21, (SELECT id FROM schedule WHERE doctor_id = 21 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 4 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 4 DAY), 'AM', 'UNPAID',
    NOW(),
    NULL,
    NOW()),

-- 限号专家真实满号预约（id 25~33，每条限号排班 3 位不同患者已支付，reserved_count = 3/3）
-- 林浩（呼吸内科主任，doctor_id = 1，明天 AM）
(2,  1,  (SELECT id FROM schedule WHERE doctor_id = 1  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:14:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:14:00')),
(8,  1,  (SELECT id FROM schedule WHERE doctor_id = 1  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 10:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 10:25:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 10:25:00')),
(10, 1,  (SELECT id FROM schedule WHERE doctor_id = 1  AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 08:30:00'),
    CONCAT(CURDATE(), ' 08:34:00'),
    CONCAT(CURDATE(), ' 08:34:00')),
-- 吴磊（骨科主任，doctor_id = 22，3 天后 AM）
(3,  22, (SELECT id FROM schedule WHERE doctor_id = 22 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 3 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:15:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:20:00')),
(12, 22, (SELECT id FROM schedule WHERE doctor_id = 22 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 3 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 09:05:00'),
    CONCAT(CURDATE(), ' 09:10:00'),
    CONCAT(CURDATE(), ' 09:10:00')),
(14, 22, (SELECT id FROM schedule WHERE doctor_id = 22 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 3 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 3 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 10:12:00'),
    CONCAT(CURDATE(), ' 10:16:00'),
    CONCAT(CURDATE(), ' 10:16:00')),
-- 赵霞（妇产科主任，doctor_id = 31，明天 AM）
(7,  31, (SELECT id FROM schedule WHERE doctor_id = 31 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:40:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:45:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:45:00')),
(13, 31, (SELECT id FROM schedule WHERE doctor_id = 31 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 08:45:00'),
    CONCAT(CURDATE(), ' 08:50:00'),
    CONCAT(CURDATE(), ' 08:50:00')),
(15, 31, (SELECT id FROM schedule WHERE doctor_id = 31 AND schedule_date = DATE_ADD(CURDATE(), INTERVAL 1 DAY) AND period = 'AM' LIMIT 1),
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'PAID',
    CONCAT(CURDATE(), ' 10:25:00'),
    CONCAT(CURDATE(), ' 10:29:00'),
    CONCAT(CURDATE(), ' 10:29:00'));

-- 回填测试预约的挂号费快照、模拟支付方式与流水号（与医生当前挂号费一致）
UPDATE appointment a
INNER JOIN doctor d ON a.doctor_id = d.id
SET a.fee = COALESCE(d.consultation_fee, 15.00),
    a.pay_method = CASE
        WHEN a.pay_time IS NULL THEN NULL
        WHEN COALESCE(d.consultation_fee, 15.00) = 0 THEN 'FREE'
        WHEN MOD(a.id, 3) = 0 THEN 'MEDICAL_INSURANCE'
        WHEN MOD(a.id, 3) = 1 THEN 'WECHAT'
        ELSE 'ALIPAY'
    END,
    a.pay_trade_no = CASE
        WHEN a.pay_time IS NULL THEN NULL
        ELSE CONCAT('SM', DATE_FORMAT(a.pay_time, '%Y%m%d%H%i%s'), LPAD(a.id, 4, '0'))
    END,
    a.refund_status = 'NONE',
    a.refund_time = NULL;


-- ============================================================
-- 3. 问诊会话表 consultation（12 条：9 条已完成 + 3 条进行中）
--    id 1~8  对应 appointment 1~8（历史已完成）
--    id 9    对应 appointment 14（今日上午中医科已完成）
--    id 10~12 对应 appointment 9~11（今日进行中：眼科/神经内科/骨科）
-- ============================================================
INSERT INTO consultation (appointment_id, patient_id, doctor_id, status, create_time, start_time, end_time, update_time) VALUES
(1,  1,  19, 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:30:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:35:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:20:00')),
(2,  2,  29, 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:40:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:40:00')),
(3,  5,  7,  'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:15:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:50:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:50:00')),
(4,  6,  5,  'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:40:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:45:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:20:00')),
(5,  7,  45, 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:50:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:55:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:30:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:30:00')),
(6,  8,  1,  'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:00:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:40:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:40:00')),
(7,  11, 38, 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:20:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:25:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:05:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:05:00')),
(8,  12, 42, 'COMPLETED',
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:10:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:15:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:50:00'),
    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:50:00')),
(14, 13, 50, 'COMPLETED',
    CONCAT(CURDATE(), ' 09:40:00'),
    CONCAT(CURDATE(), ' 09:45:00'),
    CONCAT(CURDATE(), ' 10:20:00'),
    CONCAT(CURDATE(), ' 10:20:00')),
(9,  3,  35, 'IN_PROGRESS',
    CONCAT(CURDATE(), ' 14:30:00'),
    CONCAT(CURDATE(), ' 14:35:00'),
    NULL,
    CONCAT(CURDATE(), ' 14:46:00')),
(10, 9,  11, 'IN_PROGRESS',
    CONCAT(CURDATE(), ' 09:15:00'),
    CONCAT(CURDATE(), ' 09:20:00'),
    NULL,
    CONCAT(CURDATE(), ' 09:32:00')),
(11, 10, 23, 'IN_PROGRESS',
    CONCAT(CURDATE(), ' 14:10:00'),
    CONCAT(CURDATE(), ' 14:15:00'),
    NULL,
    CONCAT(CURDATE(), ' 14:26:00'));


-- ============================================================
-- 4. 聊天消息表 chat_message（12 个会话，每个 4~6 条对话）
-- ============================================================
-- consultation 1：张小明(患者1) ↔ 王芳(普通外科19) - 骑车摔伤
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(1, 'PATIENT', 1,  '王医生，我昨天骑车摔倒，右膝盖擦伤挺大一块，自己消毒包扎了但今早有点肿。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:35:00')),
(1, 'DOCTOR',  19, '伤口有渗液吗？周围皮肤红不红？有没有发热？能正常弯曲膝盖吗？',           CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:38:00')),
(1, 'PATIENT', 1,  '有一点清亮渗液，周围微红，没发热，弯曲时有点疼但能弯。',                 CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:40:00')),
(1, 'DOCTOR',  19, '看起来是普通擦伤伴轻度炎症反应，没有明显感染迹象。建议来诊室重新清创包扎。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:42:00')),
(1, 'PATIENT', 1,  '好的，我已经到医院了，在 2 楼普通外科门诊。',                           CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:50:00')),
(1, 'DOCTOR',  19, '好的，直接进来 3 号诊室，我帮你检查伤口并换药。',                       CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 10:51:00'));

-- consultation 2：李小红(患者2) ↔ 陈敏(儿科29) - 儿童发热咳嗽
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(2, 'PATIENT', 2,  '陈医生您好，我家孩子从昨晚开始发烧，38.5度，伴有咳嗽，需要来医院吗？',    CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:05:00')),
(2, 'DOCTOR',  29, '你好，孩子多大了？除了发烧咳嗽，还有流鼻涕、呕吐或腹泻吗？',             CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:08:00')),
(2, 'PATIENT', 2,  '3岁半，有流清涕，没有腹泻，精神状态还行但食欲不太好。',                  CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:10:00')),
(2, 'DOCTOR',  29, '初步考虑急性上呼吸道感染，建议带孩子来查血常规明确病毒还是细菌感染。',   CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:12:00')),
(2, 'PATIENT', 2,  '好的，我们马上过来，谢谢医生！',                                         CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:14:00')),
(2, 'DOCTOR',  29, '路上多喝温水注意散热，到了直接来 3 楼儿科 2 号诊室找我。',               CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:16:00'));

-- consultation 3：刘建国(患者5) ↔ 张伟(心血管内科7) - 高血压复诊
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(3, 'PATIENT', 5,  '张主任您好，最近一周早上在家测血压都在 152/94 左右，偶尔感觉后脑勺发紧。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:15:00')),
(3, 'DOCTOR',  7,  '您好，平时降压药按时吃了吗？有没有出现胸闷、心慌或者视物模糊？',         CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:18:00')),
(3, 'PATIENT', 5,  '氨氯地平一直按时吃，但最近聚餐多吃得有点咸，没有胸闷心慌。',             CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:21:00')),
(3, 'DOCTOR',  7,  '高盐饮食很容易导致血压波动，今天为您复查血压血脂并微调用药，同时要严格限盐。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:25:00'));

-- consultation 4：陈思远(患者6) ↔ 李明(消化内科5) - 胃痛反酸
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(4, 'PATIENT', 6,  '李医生，这半个月经常加班晚吃饭，上腹部隐痛伴烧心反酸，晚上躺下更明显。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:45:00')),
(4, 'DOCTOR',  5,  '有没有黑便、恶心呕吐或明显体重下降？之前做过幽门螺杆菌检查吗？',         CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:48:00')),
(4, 'PATIENT', 6,  '大便正常，没吐过，前年体检测过呼气试验是阴性。',                         CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:51:00')),
(4, 'DOCTOR',  5,  '高度符合胃食管反流伴慢性胃炎表现，先规律抑酸护胃 2 周，睡前 3 小时别进食。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 14:55:00'));

-- consultation 5：周雨晴(患者7) ↔ 周雪(皮肤科45) - 过敏性湿疹
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(5, 'PATIENT', 7,  '周医生您好，最近换季手臂内侧和小腿起了好多红色小疹子，晚上特别痒。',     CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:55:00')),
(5, 'DOCTOR',  45, '皮疹有没有渗液或者脱屑？最近是否更换了沐浴露、护肤品或接触过宠物花粉？', CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 09:58:00')),
(5, 'PATIENT', 7,  '有点干燥脱皮，抓破的地方发红，上周去公园露营过。',                       CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:01:00')),
(5, 'DOCTOR',  45, '考虑过敏性皮炎/急性湿疹，开具抗组胺口服药与弱效激素乳膏外涂，切忌热水烫洗。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:05:00'));

-- consultation 6：吴志刚(患者8) ↔ 林浩(呼吸内科1) - 咳嗽咳痰
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(6, 'PATIENT', 8,  '林主任，我受凉后咳嗽快 10 天了，这两天痰偏黄稠，早上起床咳得厉害。',     CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:05:00')),
(6, 'DOCTOR',  1,  '有没有发烧、胸痛或气促？平时吸烟吗？',                                   CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:08:00')),
(6, 'PATIENT', 8,  '低烧 37.6 度，不胸痛也不喘，抽烟二十来年了。',                           CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:11:00')),
(6, 'DOCTOR',  1,  '听诊双肺呼吸音粗，考虑急性支气管炎，建议查血常规与胸片，配合祛痰和规范抗感染治疗。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:16:00'));

-- consultation 7：林婉清(患者11) ↔ 潘娟(耳鼻咽喉科38) - 过敏性鼻炎
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(7, 'PATIENT', 11, '潘医生，我每天早上起床连打十几个喷嚏，清水鼻涕止不住，鼻子堵得睡不好。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:25:00')),
(7, 'DOCTOR',  38, '伴随眼睛痒或咽喉发痒吗？往年同一季节是否也会反复发作？',                 CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:28:00')),
(7, 'PATIENT', 11, '眼睛也有点痒，去年春秋两季都犯过。',                                     CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:31:00')),
(7, 'DOCTOR',  38, '典型季节性变应性鼻炎，建议使用鼻用糖皮质激素喷雾联合氯雷他定，配合生理盐水洗鼻。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 14:36:00'));

-- consultation 8：徐明辉(患者12) ↔ 金波(口腔科42) - 智齿冠周炎
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(8, 'PATIENT', 12, '金医生，右下角最后面牙龈肿痛三天了，张嘴和吞咽都扯着疼。',               CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:15:00')),
(8, 'DOCTOR',  42, '右下方智齿之前是不是只长出来一半？脸颊外面有没有明显肿起来？',           CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:18:00')),
(8, 'PATIENT', 12, '对，只露了个头，脸稍微有点肿，没发烧。',                                 CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:21:00')),
(8, 'DOCTOR',  42, '这是典型的智齿冠周炎，先做局部冲洗消炎配合含漱液与消炎药，炎症消退后择期拔除阻生智齿。', CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:26:00'));

-- consultation 9：黄雅婷(患者13) ↔ 任静(中医科50) - 中医气血脾胃调理
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(9, 'PATIENT', 13, '任医生您好，近几个月总觉得乏力嗜睡，手脚偏凉，饭后容易腹胀，月经量也偏少。', CONCAT(CURDATE(), ' 09:45:00')),
(9, 'DOCTOR',  50, '睡眠质量怎么样？平时工作压力大不大？大便是否偏稀不成形？',               CONCAT(CURDATE(), ' 09:49:00')),
(9, 'PATIENT', 13, '入睡偏慢多梦，工作节奏挺紧的，吃凉东西就容易拉肚子。',                   CONCAT(CURDATE(), ' 09:53:00')),
(9, 'DOCTOR',  50, '结合舌淡苔白、脉细弦，属于肝郁脾虚、气血不足，先予中成药疏肝健脾益气调养 2 周观察。', CONCAT(CURDATE(), ' 09:58:00'));

-- consultation 10：王大勇(患者3) ↔ 孙浩(眼科35) - 右眼结膜炎（进行中）
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(10, 'PATIENT', 3,  '孙医生，我这两天右眼一直发红，还有点痒，是不是结膜炎？',                 CONCAT(CURDATE(), ' 14:35:00')),
(10, 'DOCTOR',  35, '有分泌物吗？早上起来眼睛能睁开吗？另外有没有佩戴隐形眼镜？',             CONCAT(CURDATE(), ' 14:40:00')),
(10, 'PATIENT', 3,  '有一些黄色分泌物，早上眼皮会粘住，没有戴隐形眼镜。',                     CONCAT(CURDATE(), ' 14:42:00')),
(10, 'DOCTOR',  35, '从症状看细菌性结膜炎可能性较大，建议来院做裂隙灯检查确认，我下午坐诊到 5 点。', CONCAT(CURDATE(), ' 14:45:00')),
(10, 'PATIENT', 3,  '好的，我现在就出发过去。',                                               CONCAT(CURDATE(), ' 14:46:00'));

-- consultation 11：郑淑芬(患者9) ↔ 郑燕(神经内科11) - 头晕头痛（进行中）
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(11, 'PATIENT', 9,  '郑医生您好，这两天起床翻身时一阵阵天旋地转，还伴着左侧太阳穴胀痛。',     CONCAT(CURDATE(), ' 09:20:00')),
(11, 'DOCTOR',  11, '每次天旋地转大概持续几秒钟还是几十分钟？有没有耳鸣、肢体麻木或吐字不清？', CONCAT(CURDATE(), ' 09:24:00')),
(11, 'PATIENT', 9,  '每次大概几十秒，静静躺一会儿能缓过来，手脚都能动，说话也清楚。',         CONCAT(CURDATE(), ' 09:28:00')),
(11, 'DOCTOR',  11, '需要重点鉴别良性阵发性位置性眩晕与后循环缺血，请您尽快到诊室做神经系统体格检查。', CONCAT(CURDATE(), ' 09:32:00'));

-- consultation 12：孙宇航(患者10) ↔ 韩磊(骨科23) - 运动踝关节扭伤（进行中）
INSERT INTO chat_message (consultation_id, sender_type, sender_id, content, send_time) VALUES
(12, 'PATIENT', 10, '韩医生，昨晚打篮球落地踩到别人脚，左脚踝外侧肿得像馒头，踩地很疼。',     CONCAT(CURDATE(), ' 14:15:00')),
(12, 'DOCTOR',  23, '昨晚扭伤后有没有冰敷？现在脚趾还能自主活动吗？外踝骨头按压有锐痛吗？',   CONCAT(CURDATE(), ' 14:19:00')),
(12, 'PATIENT', 10, '昨晚冰敷了两次，脚趾能动，外踝下方压着挺痛的。',                         CONCAT(CURDATE(), ' 14:22:00')),
(12, 'DOCTOR',  23, '先减少负重、抬高患肢，下午过来拍个踝关节正侧位片排除撕脱骨折并评估韧带损伤。', CONCAT(CURDATE(), ' 14:26:00'));


-- ============================================================
-- 5. 电子病历表 medical_record（9 条，对应全部已完成预约）
-- ============================================================
INSERT INTO medical_record (appointment_id, patient_id, doctor_id, chief_complaint, present_illness, past_history, diagnosis, advice, create_time, update_time) VALUES
(1, 1, 19,
 '右膝擦伤1天，伴局部肿胀',
 '患者昨日骑车摔倒致右膝关节前方皮肤擦伤，面积约5×3cm，自行消毒包扎，今晨发现伤口周围轻度肿胀，有少量清亮渗液，无发热，关节活动轻度受限。',
 '既往体健，无慢性病史，无药物过敏史',
 '右膝关节皮肤浅表擦伤伴轻度软组织炎症反应',
 '1. 已行清创换药，保持伤口干燥清洁；2. 每日碘伏消毒一次并外涂抗菌软膏；3. 避免剧烈弯曲摩擦，3天后复诊查看愈合情况。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:00:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:00:00')),

(2, 2, 29,
 '发热1天，体温38.5℃，伴咳嗽、流涕',
 '患儿昨晚起发热，体温最高38.5℃，伴阵发性干咳、流清涕，精神可，食欲下降，无呕吐腹泻，未自行用药。',
 '既往体健，按时接种疫苗，无药物过敏史',
 '急性上呼吸道感染（普通感冒）',
 '1. 多饮温水，注意休息；2. 体温超过38.5℃按体重口服对乙酰氨基酚混悬液；3. 若发热超3天或呼吸急促立即复诊。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:30:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:30:00')),

(3, 5, 7,
 '血压升高波动1周，伴枕部发紧',
 '患者既往高血压病史6年，近期高盐饮食后晨起自测血压150~156/92~96mmHg，伴轻度头胀，无胸痛、心悸、黑矇及下肢水肿。',
 '高血压病2级（高危），规律服用氨氯地平，无药物过敏史',
 '原发性高血压（血压控制欠佳）',
 '1. 坚持每日低盐低脂饮食（食盐<5g/日），规律有氧运动；2. 按处方调整联合用药并记录早晚家庭血压日记；3. 2周后心血管内科复诊复查血脂与血压。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:45:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:45:00')),

(4, 6, 5,
 '上腹隐痛伴反酸烧心2周',
 '患者近2周因工作熬夜、饮食不规律反复出现上腹部隐痛、餐后饱胀及夜间平卧反酸烧心，无黑便、呕血及消瘦。',
 '既往幽门螺杆菌呼气试验阴性，否认消化道溃疡及手术史',
 '胃食管反流病；慢性浅表性胃炎',
 '1. 规律三餐，避免浓茶咖啡、辛辣油腻及睡前3小时进食；2. 规范抑酸护胃治疗2周；3. 若症状反复或加重建议完善无痛胃镜检查。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:15:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:15:00')),

(5, 7, 45,
 '四肢屈侧红斑丘疹伴瘙痒5天',
 '患者上周户外露营后双前臂屈侧及小腿出现片状红斑、丘疹，伴明显瘙痒，夜间尤甚，搔抓后局部轻度脱屑，无渗液及发热。',
 '既往轻度季节性过敏史，无药物过敏史',
 '急性湿疹（过敏性皮炎）',
 '1. 避免热水烫洗与反复搔抓，洗澡后及时涂抹无香精保湿霜；2. 近期清淡饮食，避开已知花粉与刺激性洗护品；3. 规范口服抗组胺药联合局部外用药1周后随访。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:25:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:25:00')),

(6, 8, 1,
 '咳嗽、咳黄黏痰10天，伴低热2天',
 '患者10天前受凉后出现阵发性咳嗽，近2日转为黄白色黏痰，晨起为著，伴低热（37.6℃），无咯血、胸痛及明显呼吸困难。',
 '吸烟史20年（约15支/日），否认哮喘及结核病史',
 '急性气管-支气管炎',
 '1. 强烈建议戒烟，避免冷空气及油烟刺激；2. 多饮温水促进排痰，按医嘱规范抗感染与化痰治疗；3. 若高热不退或出现喘憋及时复查胸部CT。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00')),

(7, 11, 38,
 '晨起阵发性喷嚏、流清涕、鼻塞1周',
 '患者近1周每晨起连续打喷嚏十余个，伴大量清水样鼻涕、双侧交替性鼻塞及轻度眼痒，夜间睡眠受影响，无发热及脓涕。',
 '既往春秋换季反复类似发作史2年',
 '变应性鼻炎（季节性过敏性鼻炎）',
 '1. 外出佩戴口罩减少花粉尘螨接触，勤洗晒床上用品；2. 每日早晚生理盐水鼻腔冲洗，规律使用鼻用喷雾剂；3. 连续用药2周评估疗效。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:00:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:00:00')),

(8, 12, 42,
 '右下后牙牙龈肿痛3天，伴张口受限',
 '患者3天前感右下颌磨牙后区牙龈肿胀疼痛，咀嚼与吞咽时加重，伴轻度颊部肿胀与张口略受限，无高热。专科检查见右下8近中阻生，龈瓣红肿触痛。',
 '既往体健，否认高血压、糖尿病及药物过敏史',
 '右下颌智齿冠周炎（急性期）',
 '1. 已行冠周盲袋生理盐水及过氧化氢交替冲洗；2. 饭后使用含漱液保持口腔卫生，清淡软食；3. 待急性炎症完全消退后预约拍摄全景片择期拔除阻生智齿。',
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:45:00'),
 CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:45:00')),

(14, 13, 50,
 '神疲乏力、畏寒腹胀伴多梦3月余',
 '患者近3月工作劳累后出现神疲乏力、四肢不温、食后脘腹胀满、进食生冷易便溏，夜间入睡偏慢多梦，经量偏少色淡。舌质淡胖、苔白腻、脉细弦。',
 '既往体健，否认器质性胃肠及内分泌疾病史',
 '虚劳（中医辨证：肝郁脾虚、气血不足证）',
 '1. 规律作息避免熬夜，忌食生冷寒凉及油腻甜食；2. 适度开展八段锦、快走等温和运动疏解压力；3. 遵医嘱服用调理中成药2周后复诊调方。',
 CONCAT(CURDATE(), ' 10:15:00'),
 CONCAT(CURDATE(), ' 10:15:00'));


-- ============================================================
-- 6. 处方表 prescription（20 条，严格对应 9 份病历与 medicine 表 ID）
-- ============================================================
INSERT INTO prescription (record_id, medicine_id, medicine_name, specification, dosage, usage_method, days, notes, create_time) VALUES
-- record 1 (张小明 - 普通外科擦伤)
(1, 2,  '布洛芬缓释胶囊',       '0.3g×20粒',     '每次1粒',  '口服，每日2次',          3,  '饭后服用，消化道溃疡者慎用',   CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:00:00')),
(1, 29, '莫匹罗星软膏',         '5g/支',         '适量外涂', '外用，每日3次',          5,  '碘伏消毒干燥后薄涂患处',       CONCAT(DATE_SUB(CURDATE(), INTERVAL 5 DAY), ' 11:00:00')),
-- record 2 (李小红 - 儿科上呼吸道感染)
(2, 34, '对乙酰氨基酚混悬液',   '100ml:3.2g/瓶', '每次5ml',  '体温≥38.5℃时口服',      3,  '两次给药至少间隔4~6小时',      CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:30:00')),
(2, 8,  '板蓝根颗粒',           '10g×20袋',      '每次半袋', '温开水冲服，每日3次',    5,  '儿童减量，症状缓解后停药',     CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 09:30:00')),
-- record 3 (刘建国 - 心血管内科高血压)
(3, 11, '苯磺酸氨氯地平片',     '5mg×14片',      '每次1片',  '口服，每日1次，晨服',    14, '每日固定时间服药，监测血压',   CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:45:00')),
(3, 12, '阿托伐他汀钙片',       '20mg×7片',      '每次1片',  '口服，每晚1次',          14, '定期复查肝功能及血脂',         CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:45:00')),
(3, 14, '阿司匹林肠溶片',       '100mg×30片',    '每次1片',  '口服，每日1次，餐前整片吞服', 14, '注意观察有无牙龈或消化道出血', CONCAT(DATE_SUB(CURDATE(), INTERVAL 4 DAY), ' 09:45:00')),
-- record 4 (陈思远 - 消化内科胃食管反流)
(4, 3,  '奥美拉唑肠溶胶囊',     '20mg×14粒',     '每次1粒',  '口服，每日1次，早餐前空腹', 14, '整粒吞服，不可嚼碎',           CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:15:00')),
(4, 21, '铝碳酸镁咀嚼片',       '0.5g×20片',     '每次2片',  '嚼服，餐后1~2小时及睡前', 7,  '与奥美拉唑间隔1小时以上服用',  CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:15:00')),
(4, 20, '枸橼酸莫沙必利片',     '5mg×24片',      '每次1片',  '口服，每日3次，餐前服用', 7,  '促进胃动力，腹泻时减量',       CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 15:15:00')),
-- record 5 (周雨晴 - 皮肤科急性湿疹)
(5, 6,  '氯雷他定片',           '10mg×6片',      '每次1片',  '口服，每日1次，睡前',    6,  '服药期间注意避免驾驶高空作业', CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:25:00')),
(5, 30, '糠酸莫米松乳膏',       '10g/支',        '适量外涂', '外用，每日1次，薄涂患处', 7,  '避免涂抹于破溃面及眼周皮肤',   CONCAT(DATE_SUB(CURDATE(), INTERVAL 2 DAY), ' 10:25:00')),
-- record 6 (吴志刚 - 呼吸内科急性支气管炎)
(6, 1,  '阿莫西林胶囊',         '0.25g×24粒',    '每次2粒',  '口服，每日3次',          5,  '青霉素过敏者禁用，足疗程服用', CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00')),
(6, 18, '盐酸氨溴索口服溶液',   '100ml:0.6g/瓶', '每次10ml', '口服，每日3次，饭后',    5,  '多饮温水以利于稀释痰液',       CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 09:35:00')),
-- record 7 (林婉清 - 耳鼻咽喉科过敏性鼻炎)
(7, 25, '糠酸莫米松鼻喷雾剂',   '50μg×60揿',     '每侧鼻孔2喷', '鼻腔喷雾，每日1次，晨起', 14, '喷嘴朝向鼻翼外侧，避免直喷鼻中隔', CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:00:00')),
(7, 6,  '氯雷他定片',           '10mg×6片',      '每次1片',  '口服，每日1次',          6,  '症状控制后可遵医嘱停用',       CONCAT(DATE_SUB(CURDATE(), INTERVAL 1 DAY), ' 15:00:00')),
-- record 8 (徐明辉 - 口腔科智齿冠周炎)
(8, 27, '甲硝唑片',             '0.2g×24片',     '每次2片',  '口服，每日3次，饭后',    5,  '服药期间及停药7天内严禁饮酒',  CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:45:00')),
(8, 28, '复方氯己定含漱液',     '200ml/瓶',      '每次15ml', '饭后含漱2分钟吐出，每日3次', 7, '不可吞服，漱口后半小时内勿进食', CONCAT(DATE_SUB(CURDATE(), INTERVAL 3 DAY), ' 15:45:00')),
-- record 9 (黄雅婷 - 中医科气血脾胃调理)
(9, 39, '补中益气丸',           '6g×10袋',       '每次1袋',  '温水送服，每日2次',      14, '感冒发热期间暂停服用',         CONCAT(CURDATE(), ' 10:15:00')),
(9, 40, '逍遥丸',               '200丸/瓶',      '每次8丸',  '温水送服，每日3次',      14, '忌生冷油腻，保持情绪舒畅',     CONCAT(CURDATE(), ' 10:15:00'));


-- ============================================================
-- 7. 自动同步 schedule.reserved_count（严格与有效预约表记录 100% 一致）
-- ============================================================
UPDATE schedule s
JOIN (
    SELECT schedule_id, COUNT(*) AS cnt
    FROM appointment
    WHERE schedule_id IS NOT NULL
      AND status <> 'CANCELLED'
    GROUP BY schedule_id
) a ON s.id = a.schedule_id
SET s.reserved_count = LEAST(s.max_patients, a.cnt);


-- ============================================================
-- 8. 导入结果校验汇总
-- ============================================================
SELECT 'department' AS tbl, COUNT(*) AS cnt FROM department
UNION ALL SELECT 'doctor',         COUNT(*) FROM doctor
UNION ALL SELECT 'patient',        COUNT(*) FROM patient
UNION ALL SELECT 'medicine',       COUNT(*) FROM medicine
UNION ALL SELECT 'schedule',       COUNT(*) FROM schedule
UNION ALL SELECT 'appointment',    COUNT(*) FROM appointment
UNION ALL SELECT 'consultation',   COUNT(*) FROM consultation
UNION ALL SELECT 'chat_message',   COUNT(*) FROM chat_message
UNION ALL SELECT 'medical_record', COUNT(*) FROM medical_record
UNION ALL SELECT 'prescription',   COUNT(*) FROM prescription;
