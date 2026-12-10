-- ============================================================
-- 智慧医疗预约与问诊系统 — 数据库初始化脚本
-- 使用方法：在 MySQL 中执行 source init.sql
-- ============================================================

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
    FOREIGN KEY (doctor_id) REFERENCES doctor(id)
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
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    pay_time DATETIME COMMENT '支付时间',
    update_time DATETIME DEFAULT NOW() ON UPDATE NOW() COMMENT '更新时间',
    FOREIGN KEY (patient_id) REFERENCES patient(id),
    FOREIGN KEY (doctor_id) REFERENCES doctor(id),
    FOREIGN KEY (schedule_id) REFERENCES schedule(id)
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
    notes VARCHAR(500) COMMENT '注意事项',
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    FOREIGN KEY (record_id) REFERENCES medical_record(id),
    FOREIGN KEY (medicine_id) REFERENCES medicine(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='处方表';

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
    create_time DATETIME DEFAULT NOW() COMMENT '创建时间',
    FOREIGN KEY (patient_id) REFERENCES patient(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导诊记录表';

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

-- ============================================================
-- 种子数据：管理员（默认密码 admin123，首次登录后请修改）
-- ============================================================
INSERT INTO admin (username, password, role) VALUES ('admin', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', 'ADMIN');

-- ============================================================
-- 种子数据：科室
-- ============================================================
INSERT INTO department (name, description, sort_order) VALUES
('内科', '诊治发热、头痛、咳嗽、腹痛等常见内科疾病', 1),
('外科', '普通外科手术、创伤处理、骨折治疗', 2),
('儿科', '儿童常见病诊治、疫苗接种、生长发育监测', 3),
('妇产科', '妇科疾病诊治、孕期保健、分娩服务', 4),
('眼科', '眼部疾病诊治、视力矫正、白内障手术', 5),
('皮肤科', '皮肤病诊治、过敏性疾病治疗、医学美容', 6),
('骨科', '骨关节疾病诊治、运动损伤、脊柱疾病', 7),
('神经内科', '脑血管疾病、帕金森病、癫痫等神经系统疾病', 8);

-- ============================================================
-- 种子数据：医生（密码均为 doctor123，首次登录请修改）
-- 以下密码的 BCrypt 哈希对应明文 doctor123
-- ============================================================
INSERT INTO doctor (dept_id, username, password, name, gender, title, specialty, intro, status) VALUES
(1, 'zhangwei',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '张伟',   1, '主任医师',   '高血压、冠心病、糖尿病等心血管及内分泌疾病',           '从事内科临床工作30年，擅长心血管疾病及内分泌代谢疾病的诊治，发表学术论文50余篇。', 1),
(1, 'liming',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '李明',   1, '副主任医师', '慢性胃炎、消化性溃疡、肝炎等消化系统疾病',             '从事消化内科工作15年，擅长胃肠镜操作及内镜下治疗。', 1),
(2, 'wangfang', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '王芳',   2, '主任医师',   '肝胆外科、胃肠外科、腹腔镜微创手术',                   '从事普通外科工作25年，完成腹腔镜手术3000余例，擅长胆囊切除术、阑尾切除术等微创手术。', 1),
(2, 'liuqiang','$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '刘强',   1, '主治医师',   '甲状腺疾病、乳腺疾病、体表肿瘤切除',                   '毕业于北京大学医学部，从事外科临床工作8年。', 1),
(3, 'chenmin',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '陈敏',   2, '副主任医师', '小儿呼吸道感染、哮喘、过敏性鼻炎、手足口病',           '从事儿科临床工作18年，擅长儿童呼吸系统及过敏性疾病诊治。', 1),
(4, 'zhaoxia',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '赵霞',   2, '主任医师',   '高危妊娠管理、产前诊断、不孕不育诊治',                 '从事妇产科工作28年，年接生量逾500例，精湛剖宫产及妇科微创手术技术。', 1),
(5, 'sunhao',   '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '孙浩',   1, '副主任医师', '屈光不正矫正、白内障超声乳化、青光眼诊治',             '从事眼科临床工作20年，完成白内障手术逾万例。', 1),
(6, 'zhouxue',  '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '周雪',   2, '主治医师',   '痤疮、湿疹、银屑病、荨麻疹等常见皮肤病',               '从事皮肤科工作10年，擅长皮肤镜诊断及激光治疗。', 1),
(7, 'wulei',    '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '吴磊',   1, '主任医师',   '腰椎间盘突出、颈椎病、骨关节炎、运动损伤',             '从事骨科临床工作28年，擅长脊柱微创手术和关节置换术。', 1),
(8, 'zhengyan', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '郑燕',   2, '副主任医师', '脑梗死、脑出血、帕金森病、头痛、眩晕',                '从事神经内科工作16年，擅长脑血管疾病介入治疗。', 1);

-- ============================================================
-- 种子数据：患者（密码均为 123456，首次登录请修改）
-- ============================================================
INSERT INTO patient (phone, password, name, gender, age, id_card, status) VALUES
('13800001001', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '张小明', 1, 35, '110101199001011234', 1),
('13800001002', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '李小红', 2, 28, '110101199701015678', 1),
('13800001003', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '王大勇', 1, 45, '110101198001011122', 1),
('13800001004', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '赵美玲', 2, 52, '110101197301012233', 1),
('13800001005', '$2a$10$EixZaYVK1fsbw1ZfbX3OXePaWxn96p36WQoeG6Lruj3vjPGga31lW', '刘建国', 1, 62, '110101196301013344', 1);

-- ============================================================
-- 种子数据：药品库（常用药品）
-- ============================================================
INSERT INTO medicine (name, specification, manufacturer, reference_price) VALUES
('阿莫西林胶囊', '0.25g×24粒', '华北制药股份有限公司', 12.50),
('布洛芬缓释胶囊', '0.3g×20粒', '中美天津史克制药有限公司', 18.00),
('奥美拉唑肠溶胶囊', '20mg×14粒', '阿斯利康制药有限公司', 35.00),
('蒙脱石散', '3g×10袋', '博福-益普生制药有限公司', 22.00),
('硝酸咪康唑乳膏', '15g/支', '西安杨森制药有限公司', 16.50),
('氯雷他定片', '10mg×6片', '先灵葆雅制药有限公司', 15.00),
('藿香正气水', '10ml×10支', '北京同仁堂科技发展股份有限公司', 9.80),
('板蓝根颗粒', '10g×20袋', '广州白云山和记黄埔中药有限公司', 13.00),
('复方甘草片', '100片/瓶', '国药集团工业有限公司', 8.50),
('维生素C片', '0.1g×100片', '东北制药集团股份有限公司', 6.00);

-- ============================================================
-- 完成
-- ============================================================
