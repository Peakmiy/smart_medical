-- ============================================================
-- 智慧医疗预约与问诊系统 — 数据库初始化脚本
-- 使用方法：在 MySQL 中执行 source init.sql
-- ============================================================

SET NAMES utf8mb4;

DROP DATABASE IF EXISTS smart_medical;
CREATE DATABASE smart_medical DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE smart_medical;

-- ============================================================
-- 患者表
-- ============================================================
CREATE TABLE patient (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '患者ID',
    phone VARCHAR(11) NOT NULL UNIQUE COMMENT '手机号',
    password VARCHAR(255) NOT NULL COMMENT '密码（BCrypt加密）',
    name VARCHAR(50) COMMENT '姓名',
    gender TINYINT DEFAULT 0 COMMENT '性别：0-未知 1-男 2-女',
    age INT COMMENT '年龄',
    id_card VARCHAR(18) COMMENT '身份证号',
    avatar VARCHAR(500) COMMENT '头像URL',
    status TINYINT DEFAULT 1 COMMENT '状态：0-禁用 1-正常',
    create_time DATETIME DEFAULT NOW() COMMENT '注册时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='患者表';

-- ============================================================
-- 科室表
-- ============================================================
CREATE TABLE department (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '科室ID',
    name VARCHAR(100) NOT NULL COMMENT '科室名称',
    description VARCHAR(500) COMMENT '科室简介',
    sort_order INT DEFAULT 0 COMMENT '排序号',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='科室表';

-- ============================================================
-- 医生表
-- ============================================================
CREATE TABLE doctor (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '医生ID',
    dept_id BIGINT COMMENT '所属科室ID',
    username VARCHAR(50) NOT NULL UNIQUE COMMENT '登录账号',
    password VARCHAR(255) NOT NULL COMMENT '密码（BCrypt加密）',
    name VARCHAR(50) NOT NULL COMMENT '医生姓名',
    gender TINYINT DEFAULT 0 COMMENT '性别：0-未知 1-男 2-女',
    title VARCHAR(50) COMMENT '职称（主治医师/副主任医师/主任医师）',
    consultation_fee DECIMAL(10,2) NOT NULL DEFAULT 15.00 COMMENT '挂号费（元），默认按职称分级：主任医师50/副主任医师30/主治医师15',
    specialty VARCHAR(500) COMMENT '擅长领域',
    intro TEXT COMMENT '个人简介',
    avatar VARCHAR(500) COMMENT '头像URL',
    status TINYINT DEFAULT 1 COMMENT '状态：0-禁用 1-正常',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (dept_id) REFERENCES department(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医生表';

-- ============================================================
-- 排班表
-- ============================================================
CREATE TABLE schedule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '排班ID',
    doctor_id BIGINT NOT NULL COMMENT '医生ID',
    schedule_date DATE NOT NULL COMMENT '排班日期',
    period VARCHAR(10) NOT NULL COMMENT '时段：AM-上午 PM-下午',
    max_patients INT DEFAULT 20 COMMENT '最大接诊人数',
    reserved_count INT DEFAULT 0 COMMENT '已预约人数',
    status TINYINT DEFAULT 1 COMMENT '状态：0-停诊 1-正常',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (doctor_id) REFERENCES doctor(id),
    UNIQUE KEY uk_doctor_date_period (doctor_id, schedule_date, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='排班表';

-- ============================================================
-- 预约表
-- ============================================================
CREATE TABLE appointment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '预约ID',
    patient_id BIGINT NOT NULL COMMENT '患者ID',
    doctor_id BIGINT NOT NULL COMMENT '医生ID',
    schedule_id BIGINT COMMENT '排班ID',
    appointment_date DATE NOT NULL COMMENT '就诊日期',
    period VARCHAR(10) NOT NULL COMMENT '时段：AM-上午 PM-下午',
    status VARCHAR(20) DEFAULT 'UNPAID' COMMENT '状态：UNPAID-待支付 PAID-已支付 IN_PROGRESS-就诊中 COMPLETED-已完成 CANCELLED-已取消',
    fee DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '挂号费快照（元，下单时固化）',
    pay_method VARCHAR(20) COMMENT '支付方式：WECHAT-微信支付 ALIPAY-支付宝 MEDICAL_INSURANCE-医保个人账户 FREE-免支付义诊',
    pay_trade_no VARCHAR(64) COMMENT '模拟支付交易流水号',
    refund_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE-未退款 REFUNDED-已退款',
    refund_time DATETIME COMMENT '退款时间',
    cancel_reason VARCHAR(255) COMMENT '取消原因（如患者主动取消、超时未支付、排班停诊等）',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    pay_time DATETIME COMMENT '支付时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    active_flag TINYINT GENERATED ALWAYS AS (IF(status = 'CANCELLED', NULL, 1)) VIRTUAL COMMENT '有效预约标记（仅非CANCELLED为1，用于唯一索引防并发重复挂号）',
    FOREIGN KEY (patient_id) REFERENCES patient(id),
    FOREIGN KEY (doctor_id) REFERENCES doctor(id),
    FOREIGN KEY (schedule_id) REFERENCES schedule(id),
    UNIQUE KEY uk_patient_schedule_active (patient_id, schedule_id, active_flag),
    KEY idx_appointment_status_create_time (status, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约表';

-- ============================================================
-- 问诊会话表
-- ============================================================
CREATE TABLE consultation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '问诊ID',
    appointment_id BIGINT NOT NULL COMMENT '预约ID',
    patient_id BIGINT NOT NULL COMMENT '患者ID',
    doctor_id BIGINT NOT NULL COMMENT '医生ID',
    status VARCHAR(20) DEFAULT 'IN_PROGRESS' COMMENT '状态：IN_PROGRESS-进行中 COMPLETED-已完成',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    start_time DATETIME COMMENT '开始时间',
    end_time DATETIME COMMENT '结束时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (appointment_id) REFERENCES appointment(id),
    UNIQUE KEY uk_appointment_id (appointment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='问诊会话表';

-- ============================================================
-- 聊天消息表
-- ============================================================
CREATE TABLE chat_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '消息ID',
    consultation_id BIGINT NOT NULL COMMENT '问诊ID',
    sender_type VARCHAR(10) NOT NULL COMMENT '发送者类型：PATIENT-患者 DOCTOR-医生',
    sender_id BIGINT NOT NULL COMMENT '发送者ID',
    content TEXT COMMENT '文字内容',
    image_url VARCHAR(500) COMMENT '图片URL',
    send_time DATETIME DEFAULT NOW() COMMENT '发送时间',
    FOREIGN KEY (consultation_id) REFERENCES consultation(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息表';

-- ============================================================
-- 电子病历表
-- ============================================================
CREATE TABLE medical_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '病历ID',
    appointment_id BIGINT NOT NULL COMMENT '预约ID',
    patient_id BIGINT COMMENT '患者ID',
    doctor_id BIGINT COMMENT '医生ID',
    chief_complaint VARCHAR(500) COMMENT '主诉',
    present_illness TEXT COMMENT '现病史',
    past_history TEXT COMMENT '既往史',
    diagnosis VARCHAR(500) COMMENT '诊断',
    advice TEXT COMMENT '医嘱',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (appointment_id) REFERENCES appointment(id),
    UNIQUE KEY uk_appointment_id (appointment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电子病历表';

-- ============================================================
-- 药品库表
-- ============================================================
CREATE TABLE medicine (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '药品ID',
    name VARCHAR(100) NOT NULL COMMENT '药品名称',
    specification VARCHAR(100) COMMENT '规格',
    manufacturer VARCHAR(200) COMMENT '生产厂家',
    reference_price DECIMAL(10,2) COMMENT '参考价格',
    stock INT NOT NULL DEFAULT 100 COMMENT '库存数量（盒/瓶/支）',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：0-下架 1-上架',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='药品库表';

-- ============================================================
-- 处方表
-- ============================================================
CREATE TABLE prescription (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '处方ID',
    record_id BIGINT NOT NULL COMMENT '病历ID',
    medicine_id BIGINT COMMENT '药品ID',
    medicine_name VARCHAR(100) COMMENT '药品名称（冗余）',
    specification VARCHAR(100) COMMENT '规格',
    dosage VARCHAR(50) COMMENT '用量',
    usage_method VARCHAR(100) COMMENT '用法',
    days INT COMMENT '天数',
    quantity INT NOT NULL DEFAULT 1 COMMENT '开药数量（盒/瓶/支）',
    unit_price DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '开方单价快照（元）',
    subtotal DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '小计金额（元，单价×数量）',
    notes VARCHAR(500) COMMENT '注意事项',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (record_id) REFERENCES medical_record(id),
    FOREIGN KEY (medicine_id) REFERENCES medicine(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='处方表';

-- ============================================================
-- 处方结算与发药单表（按病历聚合）
-- ============================================================
CREATE TABLE prescription_order (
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

-- ============================================================
-- 管理员表
-- ============================================================
CREATE TABLE admin (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '管理员ID',
    username VARCHAR(50) NOT NULL UNIQUE COMMENT '登录账号',
    password VARCHAR(255) NOT NULL COMMENT '密码（BCrypt加密）',
    role VARCHAR(20) DEFAULT 'ADMIN' COMMENT '角色',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员表';

-- ============================================================
-- AI导诊记录表
-- ============================================================
CREATE TABLE ai_diagnosis (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '记录ID',
    patient_id BIGINT COMMENT '患者ID',
    session_id BIGINT COMMENT '所属会话ID（nullable 兼容历史数据）',
    symptoms_input TEXT COMMENT '症状输入',
    ai_response TEXT COMMENT 'AI回复',
    sources_json TEXT COMMENT 'RAG检索参考依据列表（JSON数组，nullable 兼容历史数据）',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    FOREIGN KEY (patient_id) REFERENCES patient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导诊记录表';

-- ============================================================
-- 医疗RAG知识库文档表（元数据与正文由MySQL托管，切片与向量同步至Chroma）
-- ============================================================
CREATE TABLE knowledge_document (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '文档ID',
    title VARCHAR(200) NOT NULL COMMENT '文档标题',
    category VARCHAR(32) NOT NULL COMMENT '分类：TRIAGE_GUIDE-分诊红旗指南 DRUG_MANUAL-院内药品说明书 HOSPITAL_GUIDE-本院就医指南',
    source VARCHAR(200) COMMENT '来源标识或原始文件名',
    content LONGTEXT NOT NULL COMMENT '文档正文（Markdown/纯文本）',
    chunk_count INT NOT NULL DEFAULT 0 COMMENT '向量库切片数量',
    index_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '索引状态：PENDING-待索引 INDEXED-已索引 FAILED-索引失败',
    index_error VARCHAR(500) COMMENT '最近一次索引失败原因',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：0-停用 1-启用',
    last_indexed_time DATETIME COMMENT '最近成功索引时间',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    KEY idx_knowledge_category_status (category, status),
    KEY idx_knowledge_index_status (index_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医疗RAG知识库文档表';

-- ============================================================
-- AI导诊会话表（每个会话对应 agent 端一个 thread_id）
-- ============================================================
CREATE TABLE ai_diagnosis_session (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '会话ID',
    patient_id BIGINT NOT NULL COMMENT '患者ID',
    title VARCHAR(200) COMMENT '会话标题（取自首条症状前 30 字）',
    thread_id VARCHAR(100) NOT NULL COMMENT 'agent 端 thread_id',
    message_count INT DEFAULT 0 COMMENT '该会话累计问答数',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间（任一消息写入时刷新）',
    FOREIGN KEY (patient_id) REFERENCES patient(id),
    INDEX idx_patient_update (patient_id, update_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导诊会话表';

-- ============================================================
-- 增量补丁：已有 ai_diagnosis 表时只追加 session_id 列
-- （对老库可以单独执行本段）
-- ============================================================
-- ALTER TABLE ai_diagnosis ADD COLUMN session_id BIGINT COMMENT '所属会话ID（nullable 兼容历史数据）' AFTER patient_id;
-- 老库升级挂号费与支付/退款字段可直接执行 db/migration_consultation_fee.sql

-- ============================================================
-- 种子数据：管理员（默认密码 admin123，首次登录后请修改）
-- ============================================================
INSERT INTO admin (username, password, role) VALUES ('admin', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', 'ADMIN');

-- ============================================================
-- 种子数据：科室（18 个综合医院标准门诊科室）
-- ============================================================
INSERT INTO department (name, description, sort_order) VALUES
('呼吸内科',   '诊治感冒、肺炎、支气管炎、哮喘、慢阻肺及慢性咳嗽等呼吸系统疾病', 1),
('消化内科',   '诊治急慢性胃炎、消化性溃疡、反流性食管炎、腹泻及肝胆胰内科疾病', 2),
('心血管内科', '诊治高血压、冠心病、心律失常、心力衰竭及高脂血症等心血管疾病', 3),
('神经内科',   '诊治脑血管疾病、头痛、眩晕、失眠、癫痫及帕金森病等神经系统疾病', 4),
('内分泌科',   '诊治糖尿病、甲状腺疾病、痛风、骨质疏松及代谢综合征等内分泌疾病', 5),
('肾内科',     '诊治急慢性肾炎、肾病综合征、尿路感染、蛋白尿及慢性肾脏病管理', 6),
('普通外科',   '诊治肝胆结石、胃肠外科、阑尾炎、甲状腺与乳腺外科及体表肿物手术', 7),
('骨科',       '诊治骨折创伤、腰椎间盘突出、颈椎病、骨关节炎及运动损伤康复', 8),
('泌尿外科',   '诊治泌尿系结石、前列腺增生、前列腺炎、血尿及泌尿生殖系统疾病', 9),
('儿科',       '诊治儿童发热、呼吸道与消化道感染、过敏性哮喘及生长发育评估', 10),
('妇产科',     '诊治妇科炎症、月经失调、孕期产检、高危妊娠管理及产后保健', 11),
('眼科',       '诊治结膜炎、干眼症、屈光不正、白内障、青光眼及眼底疾病', 12),
('耳鼻咽喉科', '诊治鼻炎、鼻窦炎、中耳炎、耳鸣眩晕、咽喉炎及扁桃体疾病', 13),
('口腔科',     '诊治龋齿、牙髓炎、牙周病、智齿冠周炎、口腔溃疡及牙齿矫正修复', 14),
('皮肤科',     '诊治湿疹、荨麻疹、痤疮、皮炎、银屑病及常见皮肤感染与过敏性疾病', 15),
('精神心理科', '诊治焦虑抑郁障碍、睡眠障碍、强迫情绪、青少年心理及压力情绪疏导', 16),
('中医科',     '擅长中医体质调理、亚健康干预、慢病中西医结合治疗及脾胃气血调养', 17),
('全科医学科', '常见病多发病首诊、慢病综合管理、体检报告解读及多系统症状初步评估', 18);

-- ============================================================
-- 种子数据：医生（18 个科室 × 每科 3 名 = 54 名，密码均由 DataInitializer 初始化为 doctor123）
-- 排列规律：每科依次为 主任医师 / 副主任医师 / 主治医师
-- 保留原 10 个测试医生账号：zhangwei、liming、wangfang、liuqiang、chenmin、
--                          zhaoxia、sunhao、zhouxue、wulei、zhengyan
-- ============================================================
INSERT INTO doctor (dept_id, username, password, name, gender, title, specialty, intro, status) VALUES
-- 1. 呼吸内科（id 1~3）
(1,  'linhao',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '林浩',   1, '主任医师',   '慢阻肺、支气管哮喘、肺部感染及间质性肺病诊治',             '从事呼吸内科临床工作26年，擅长疑难肺部感染与呼吸重症救治，熟练开展支气管镜检查。', 1),
(1,  'xujing',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '徐静',   2, '副主任医师', '慢性咳嗽、支气管扩张、肺结节随访及睡眠呼吸暂停',           '医学硕士，从事呼吸与危重症医学工作15年，擅长慢性咳嗽病因排查与肺功能评估。', 1),
(1,  'gaofeng',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '高峰',   1, '主治医师',   '急性上呼吸道感染、社区获得性肺炎、支气管炎及戒烟门诊',     '呼吸内科主治医师，临床工作8年，耐心细致，擅长常见呼吸道感染规范化抗感染治疗。', 1),
-- 2. 消化内科（id 4~6）
(2,  'hejian',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '何建',   1, '主任医师',   '消化道早癌内镜筛查、肝硬化、炎症性肠病及重症胰腺炎',       '从事消化内科工作28年，完成胃肠镜诊疗逾2万例，擅长内镜下微创切除手术。', 1),
(2,  'liming',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '李明',   1, '副主任医师', '慢性胃炎、消化性溃疡、幽门螺杆菌感染及肝炎诊治',           '从事消化内科工作15年，擅长胃肠镜操作、内镜下治疗及幽门螺杆菌个体化根除方案。', 1),
(2,  'songlin',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '宋琳',   2, '主治医师',   '胃食管反流病、功能性消化不良、肠易激综合征及脂肪肝',       '消化内科主治医师，从事临床工作9年，注重消化道功能性疾病与饮食生活方式管理。', 1),
-- 3. 心血管内科（id 7~9）
(3,  'zhangwei',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '张伟',   1, '主任医师',   '高血压、冠心病、心力衰竭及复杂心血管疾病综合诊治',         '从事心血管内科临床工作30年，擅长冠心病介入评估与难治性高血压规范管理，发表论文50余篇。', 1),
(3,  'huangmei',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '黄梅',   2, '副主任医师', '房颤、室早等心律失常、冠心病二级预防及高脂血症管理',       '医学博士，从事心血管临床工作16年，擅长心电图及动态心电分析与抗凝治疗管理。', 1),
(3,  'yangbo',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '杨波',   1, '主治医师',   '原发性高血压、胸闷心悸评估、心肌炎及心血管健康随访',       '心血管内科主治医师，临床工作8年，擅长中青年高血压及胸痛胸闷初筛鉴别。', 1),
-- 4. 神经内科（id 10~12）
(4,  'chengang',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '陈刚',   1, '主任医师',   '急性脑卒中、癫痫、帕金森病及阿尔茨海默病等神经变性病',     '从事神经内科临床工作27年，中华医学会神经病学分会委员，擅长脑血管病危重症诊治。', 1),
(4,  'zhengyan',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '郑燕',   2, '副主任医师', '脑梗死、脑出血、帕金森病、偏头痛及前庭性眩晕',             '从事神经内科工作16年，擅长脑血管疾病介入治疗及各类原发性头痛、头晕规范诊疗。', 1),
(4,  'luxin',     '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '卢鑫',   1, '主治医师',   '面神经炎、周围神经病变、睡眠障碍及记忆力减退评估',         '神经内科主治医师，临床工作7年，擅长肌电图解读与周围神经病诊疗。', 1),
-- 5. 内分泌科（id 13~15）
(5,  'guomin',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '郭敏',   2, '主任医师',   '1型/2型糖尿病及其并发症、甲状腺结节、甲亢甲减及垂体疾病',  '从事内分泌代谢科工作25年，擅长疑难血糖精细化调控及妊娠期甲状腺疾病管理。', 1),
(5,  'tangjun',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '唐军',   1, '副主任医师', '高尿酸血症与痛风、骨质疏松、肥胖代谢综合征及肾上腺疾病',   '内分泌科副主任医师，临床工作14年，擅长痛风长期达标治疗及肥胖综合干预。', 1),
(5,  'dengya',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '邓雅',   2, '主治医师',   '糖尿病饮食运动指导、桥本甲状腺炎、低血糖及代谢指标异常',   '内分泌科主治医师，临床工作7年，擅长糖尿病慢病随访与动态血糖监测分析。', 1),
-- 6. 肾内科（id 16~18）
(6,  'fengtao',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '冯涛',   1, '主任医师',   'IgA肾病、肾病综合征、糖尿病肾病及慢性肾衰竭一体化治疗',    '从事肾脏内科工作24年，擅长肾活检病理分析及慢性肾脏病延缓进展管理。', 1),
(6,  'caoli',     '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '曹丽',   2, '副主任医师', '血尿与蛋白尿鉴别、狼疮性肾炎、高血压肾损害及透析随访',     '肾内科副主任医师，临床工作15年，擅长原发与继发性肾小球疾病免疫抑制治疗。', 1),
(6,  'pengfei',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '彭飞',   1, '主治医师',   '复杂性尿路感染、急性肾损伤筛查、高尿酸肾病及水肿查因',     '肾内科主治医师，临床工作8年，擅长泌尿系统感染规范抗感染及肾功能保护指导。', 1),
-- 7. 普通外科（id 19~21）
(7,  'wangfang',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '王芳',   2, '主任医师',   '肝胆外科、胃肠外科、胆囊结石及腹腔镜微创手术',             '从事普通外科工作25年，完成腹腔镜手术3000余例，擅长胆囊切除术、阑尾切除术等微创手术。', 1),
(7,  'xiebin',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '谢斌',   1, '副主任医师', '腹股沟疝微创修补、肛肠疾病、肠梗阻及腹部外伤诊治',         '普通外科副主任医师，临床工作16年，擅长无张力疝修补术及痔疮肛瘘微创治疗。', 1),
(7,  'liuqiang',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '刘强',   1, '主治医师',   '甲状腺结节、乳腺结节、浅表肿物切除及外伤清创缝合',         '毕业于北京大学医学部，从事外科临床工作8年，擅长甲乳外科评估与门诊小手术。', 1),
-- 8. 骨科（id 22~24）
(8,  'wulei',     '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '吴磊',   1, '主任医师',   '腰椎间盘突出、颈椎病、骨关节炎及人工关节置换术',           '从事骨科临床工作28年，擅长脊柱微创手术和膝髋关节置换术，临床经验丰富。', 1),
(8,  'hanlei',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '韩磊',   1, '副主任医师', '运动医学损伤、半月板撕裂、肩袖损伤及关节镜微创手术',       '骨科副主任医师，临床工作14年，擅长膝肩踝关节镜微创手术与运动康复指导。', 1),
(8,  'shiyan',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '石岩',   1, '主治医师',   '四肢骨折复位、踝关节扭伤、腱鞘炎、网球肘及腰肌劳损',       '骨科主治医师，临床工作7年，擅长常见骨创伤处理、支具固定及疼痛保守治疗。', 1),
-- 9. 泌尿外科（id 25~27）
(9,  'mayong',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '马勇',   1, '主任医师',   '泌尿系肿瘤微创手术、复杂肾结石及前列腺增生激光手术',       '从事泌尿外科工作24年，擅长腹腔镜及输尿管软镜微创碎石取石技术。', 1),
(9,  'luohui',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '罗辉',   1, '副主任医师', '输尿管结石、良性前列腺增生、精索静脉曲张及男科疾病',       '泌尿外科副主任医师，临床工作15年，擅长结石排石方案制定与前列腺疾病个体化治疗。', 1),
(9,  'yankai',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '严凯',   1, '主治医师',   '急性膀胱炎、慢性前列腺炎、血尿查因及包皮环切门诊手术',     '泌尿外科主治医师，临床工作8年，细致严谨，擅长泌尿生殖系感染与常见男科诊疗。', 1),
-- 10. 儿科（id 28~30）
(10, 'shenlan',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '沈兰',   2, '主任医师',   '儿童疑难发热、重症肺炎、川崎病及儿童矮小症性早熟评估',     '从事儿科临床工作26年，擅长儿童呼吸、免疫及生长发育疾病的综合诊治。', 1),
(10, 'chenmin',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '陈敏',   2, '副主任医师', '小儿呼吸道感染、支气管哮喘、过敏性鼻炎及手足口病',         '从事儿科临床工作18年，擅长儿童呼吸系统及过敏性疾病诊治，深受家长信赖。', 1),
(10, 'jiangting', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '蒋婷',   2, '主治医师',   '小儿腹泻、婴幼儿湿疹、营养喂养指导及儿童保健随访',         '儿科主治医师，临床工作8年，温柔耐心，擅长婴幼儿消化系统疾病与科学育儿指导。', 1),
-- 11. 妇产科（id 31~33）
(11, 'zhaoxia',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '赵霞',   2, '主任医师',   '高危妊娠管理、产前诊断、子宫肌瘤及妇科微创手术',           '从事妇产科工作28年，年接生量逾500例，精通剖宫产及宫腹腔镜微创手术技术。', 1),
(11, 'qianli',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '钱莉',   2, '副主任医师', '多囊卵巢综合征、月经失调、更年期保健及宫颈病变筛查',       '妇产科副主任医师，临床工作15年，擅长妇科内分泌疾病与宫颈癌规范筛查。', 1),
(11, 'yuanyuan',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '袁媛',   2, '主治医师',   '常规孕期产检、妇科炎症诊治、避孕咨询及产后盆底康复',       '妇产科主治医师，临床工作7年，亲切细致，擅长围产期保健及常见妇科炎症规范治疗。', 1),
-- 12. 眼科（id 34~36）
(12, 'liangping', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '梁平',   1, '主任医师',   '复杂眼底病、糖尿病视网膜病变、黄斑病变及青光眼手术',       '从事眼科临床与科研工作25年，擅长玻璃体视网膜手术及眼底激光治疗。', 1),
(12, 'sunhao',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '孙浩',   1, '副主任医师', '屈光不正矫正、白内障超声乳化、结膜炎及青光眼诊治',         '从事眼科临床工作20年，完成白内障超声乳化手术逾万例，临床经验深厚。', 1),
(12, 'weichen',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '魏晨',   2, '主治医师',   '干眼症、视疲劳、麦粒肿、青少年近视防控及角膜接触镜验配',   '眼科主治医师，临床工作8年，擅长眼表疾病理疗与青少年屈光发育档案管理。', 1),
-- 13. 耳鼻咽喉科（id 37~39）
(13, 'dongwei',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '董伟',   1, '主任医师',   '慢性鼻窦炎鼻息肉鼻内镜手术、声带息肉及头颈部肿物',         '从事耳鼻咽喉头颈外科工作23年，擅长鼻内镜微创外科及喉显微手术。', 1),
(13, 'panjuan',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '潘娟',   2, '副主任医师', '耳石症复位、突发性耳聋、耳鸣眩晕及分泌性中耳炎',           '耳鼻咽喉科副主任医师，临床工作14年，擅长前庭功能评估与听力障碍康复。', 1),
(13, 'xiaoyu',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '肖宇',   1, '主治医师',   '过敏性鼻炎、急慢性咽喉炎、扁桃体炎及外耳道炎诊治',         '耳鼻咽喉科主治医师，临床工作7年，擅长鼻炎脱敏咨询及常见耳鼻喉门诊诊疗。', 1),
-- 14. 口腔科（id 40~42）
(14, 'chengming', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '程明',   1, '主任医师',   '口腔种植修复、复杂阻生智齿微创拔除及颞下颌关节紊乱',       '从事口腔颌面外科与种植工作22年，擅长数字化微创种植与复杂牙拔除术。', 1),
(14, 'fanying',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '范颖',   2, '副主任医师', '牙体牙髓显微根管治疗、牙周系统治疗及儿童青少年正畸',       '口腔科副主任医师，临床工作13年，擅长无痛显微根管治疗及隐形矫治设计。', 1),
(14, 'jinbo',     '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '金波',   1, '主治医师',   '龋齿美学充填、智齿冠周炎、牙龈出血、口腔溃疡及洁牙护理',   '口腔科主治医师，临床工作7年，操作轻柔，擅长常见牙体修复与口腔黏膜病诊治。', 1),
-- 15. 皮肤科（id 43~45）
(15, 'yeqing',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '叶青',   2, '主任医师',   '特应性皮炎、重度银屑病生物制剂治疗、白癜风及免疫性皮肤病', '从事皮肤性病科工作25年，擅长疑难慢性复发性皮肤病的个体化长期管理。', 1),
(15, 'dujian',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '杜健',   1, '副主任医师', '带状疱疹、真菌性皮肤病、脱发诊疗及皮肤外科肿物切除',       '皮肤科副主任医师，临床工作14年，擅长皮肤影像诊断及毛发疾病规范治疗。', 1),
(15, 'zhouxue',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '周雪',   2, '主治医师',   '痤疮、湿疹、银屑病、荨麻疹等常见皮肤病及激光美容',         '从事皮肤科工作10年，擅长皮肤镜诊断、过敏原筛查及光电联合治疗。', 1),
-- 16. 精神心理科（id 46~48）
(16, 'baiyun',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '白云',   2, '主任医师',   '抑郁障碍、广泛性焦虑、双相情感障碍及顽固性失眠诊治',       '从事精神医学临床工作24年，擅长情感障碍药物与心理联合干预。', 1),
(16, 'cuihao',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '崔浩',   1, '副主任医师', '强迫障碍、惊恐发作、躯体化症状及认知行为治疗（CBT）',      '国家二级心理咨询师、副主任医师，临床工作13年，擅长焦虑相关障碍的系统干预。', 1),
(16, 'jiangnan',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '江南',   2, '主治医师',   '青少年情绪困扰、职场倦怠压力调节及轻中度睡眠障碍评估',     '精神心理科主治医师，临床工作7年，善于倾听共情，擅长心理测评与情绪疏导。', 1),
-- 17. 中医科（id 49~51）
(17, 'zhonghua',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '钟华',   1, '主任医师',   '脾胃病中医辨证施治、慢性咳喘调理及肿瘤术后扶正康复',       '省级名中医传承人，从事中医内科临床29年，擅用经方调理疑难杂病。', 1),
(17, 'renjing',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '任静',   2, '副主任医师', '中医妇科月经不调、产后调理、失眠多梦及更年期综合调养',     '中医科副主任医师，临床工作15年，擅长中药内服结合体质辨识调理气血阴阳。', 1),
(17, 'tianyu',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '田宇',   1, '主治医师',   '亚健康疲劳、颈肩腰腿痛针灸理疗、湿热体质及四季养生调理',   '中医科主治医师，临床工作8年，擅长针药并用治疗颈腰劳损与功能性胃肠不适。', 1),
-- 18. 全科医学科（id 52~54）
(18, 'hujun',     '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '胡军',   1, '主任医师',   '多病共存综合管理、未分化症状首诊排查及老年综合评估',       '从事大内科及全科医学工作26年，擅长多系统共病用药整合与疑难初筛转诊。', 1),
(18, 'liuxia',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '柳霞',   2, '副主任医师', '体检异常指标解读、高血压糖尿病社区规范随访及健康风险评估', '全科医学科副主任医师，临床工作14年，擅长个体化体检方案与慢病长期随访。', 1),
(18, 'dingkai',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '丁凯',   1, '主治医师',   '发热咳嗽腹痛等常见病首诊、疫苗咨询及家庭健康管理指导',     '全科医学科主治医师，临床工作7年，沟通亲和，擅长常见多发病规范初诊处理。', 1);

-- 按职称初始化全部种子医生的默认挂号费（主任医师 50 / 副主任医师 30 / 主治医师 15）
UPDATE doctor
SET consultation_fee = CASE title
    WHEN '主任医师'   THEN 50.00
    WHEN '副主任医师' THEN 30.00
    ELSE 15.00
END;

-- ============================================================
-- 种子数据：患者（共 15 名，密码均由 DataInitializer 初始化为 123456）
-- ============================================================
INSERT INTO patient (phone, password, name, gender, age, id_card, status) VALUES
('13800001001', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '张小明', 1, 35, '110101199101011234', 1),
('13800001002', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '李小红', 2, 28, '110101199801015678', 1),
('13800001003', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '王大勇', 1, 45, '110101198101011122', 1),
('13800001004', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '赵美玲', 2, 52, '110101197401012233', 1),
('13800001005', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '刘建国', 1, 62, '110101196401013344', 1),
('13800001006', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '陈思远', 1, 31, '310104199505121815', 1),
('13800001007', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '周雨晴', 2, 25, '330106200103182428', 1),
('13800001008', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '吴志刚', 1, 56, '320102197009213517', 1),
('13800001009', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '郑淑芬', 2, 67, '440106195911084624', 1),
('13800001010', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '孙宇航', 1, 22, '110108200407152913', 1),
('13800001011', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '林婉清', 2, 34, '440305199208261726', 1),
('13800001012', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '徐明辉', 1, 41, '510107198504032819', 1),
('13800001013', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '黄雅婷', 2, 29, '350102199710193622', 1),
('13800001014', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '高建华', 1, 50, '420106197602241911', 1),
('13800001015', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '宋佳宁', 2, 38, '120101198806142520', 1);

-- ============================================================
-- 种子数据：药品库（40 种常见门诊及专科药品）
-- ============================================================
INSERT INTO medicine (name, specification, manufacturer, reference_price) VALUES
-- 原有常用药品（id 1~10）
('阿莫西林胶囊',         '0.25g×24粒',    '华北制药股份有限公司',               12.50),
('布洛芬缓释胶囊',       '0.3g×20粒',     '中美天津史克制药有限公司',           18.00),
('奥美拉唑肠溶胶囊',     '20mg×14粒',     '阿斯利康制药有限公司',               35.00),
('蒙脱石散',             '3g×10袋',       '博福-益普生制药有限公司',            22.00),
('硝酸咪康唑乳膏',       '15g/支',        '西安杨森制药有限公司',               16.50),
('氯雷他定片',           '10mg×6片',      '先灵葆雅制药有限公司',               15.00),
('藿香正气水',           '10ml×10支',     '北京同仁堂科技发展股份有限公司',      9.80),
('板蓝根颗粒',           '10g×20袋',      '广州白云山和记黄埔中药有限公司',     13.00),
('复方甘草片',           '100片/瓶',      '国药集团工业有限公司',                8.50),
('维生素C片',            '0.1g×100片',    '东北制药集团股份有限公司',            6.00),
-- 心血管与代谢内分泌（id 11~16）
('苯磺酸氨氯地平片',     '5mg×14片',      '辉瑞制药有限公司',                   26.00),
('阿托伐他汀钙片',       '20mg×7片',      '辉瑞制药有限公司',                   32.50),
('酒石酸美托洛尔片',     '25mg×20片',     '阿斯利康制药有限公司',               14.80),
('阿司匹林肠溶片',       '100mg×30片',    '拜耳医药保健有限公司',               16.20),
('盐酸二甲双胍缓释片',   '0.5g×30片',     '中美上海施贵宝制药有限公司',         24.00),
('左甲状腺素钠片',       '50μg×100片',    '默克制药（江苏）有限公司',           29.50),
-- 呼吸与消化专科（id 17~22）
('孟鲁司特钠片',         '10mg×5片',      '杭州默沙东制药有限公司',             38.00),
('盐酸氨溴索口服溶液',   '100ml:0.6g/瓶', '上海勃林格殷格翰药业有限公司',       28.50),
('布地奈德吸入气雾剂',   '200μg×100揿',   '阿斯利康制药有限公司',               76.00),
('枸橼酸莫沙必利片',     '5mg×24片',      '鲁南贝特制药有限公司',               21.50),
('铝碳酸镁咀嚼片',       '0.5g×20片',     '拜耳医药保健有限公司',               25.00),
('双歧杆菌三联活菌胶囊', '0.21g×24粒',    '上海上药信谊药厂有限公司',           39.00),
-- 眼耳鼻咽喉与口腔专科（id 23~28）
('左氧氟沙星滴眼液',     '5ml:24.4mg/支', '参天制药（中国）有限公司',           24.50),
('玻璃酸钠滴眼液',       '5ml:5mg/支',    '参天制药（中国）有限公司',           36.00),
('糠酸莫米松鼻喷雾剂',   '50μg×60揿',     '默沙东中国制药有限公司',             58.00),
('桉柠蒎肠溶胶囊',       '0.3g×18粒',    '北京九和药业有限公司',               34.00),
('甲硝唑片',             '0.2g×24片',    '康美保宁（四川）制药有限公司',        7.50),
('复方氯己定含漱液',     '200ml/瓶',      '江苏知原药业股份有限公司',           19.00),
-- 皮肤、骨科与泌尿专科（id 29~33）
('莫匹罗星软膏',         '5g/支',         '中美天津史克制药有限公司',           21.00),
('糠酸莫米松乳膏',       '10g/支',        '拜耳医药（上海）有限公司',           23.50),
('塞来昔布胶囊',         '0.2g×6粒',      '辉瑞制药有限公司',                   42.00),
('氟比洛芬凝胶贴膏',     '40mg×6贴',      '北京泰德制药股份有限公司',           68.00),
('盐酸坦索罗辛缓释胶囊', '0.2mg×10粒',    '安斯泰来制药（中国）有限公司',       45.00),
-- 儿科、神经、心理与中医专科（id 34~40）
('对乙酰氨基酚混悬液',   '100ml:3.2g/瓶', '上海强生制药有限公司',               24.00),
('甲钴胺片',             '0.5mg×20片',    '卫材（中国）药业有限公司',           27.00),
('盐酸氟桂利嗪胶囊',     '5mg×20粒',     '西安杨森制药有限公司',               19.50),
('右佐匹克隆片',         '3mg×7片',      '江苏天士力帝益药业有限公司',         36.50),
('草酸艾司西酞普兰片',   '10mg×7片',     '西安杨森制药有限公司',               52.00),
('补中益气丸',           '6g×10袋',       '北京同仁堂股份有限公司',             18.50),
('逍遥丸',               '200丸/瓶',      '兰州佛慈制药股份有限公司',           16.00);

-- ============================================================
-- 完成
-- ============================================================
