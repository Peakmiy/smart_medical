-- ============================================================
-- 增量迁移脚本：为已有数据库补充 RAG 医疗知识库表与 AI 导诊参考依据字段
-- 执行方式：USE smart_medical; source migration_rag_knowledge.sql;
-- ============================================================

USE smart_medical;

-- 1. 为 ai_diagnosis 表补充 RAG 参考依据 JSON 字段（兼容历史记录）
SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'ai_diagnosis'
      AND COLUMN_NAME = 'sources_json'
);
SET @sql := IF(
    @col_exists = 0,
    'ALTER TABLE ai_diagnosis ADD COLUMN sources_json TEXT COMMENT ''RAG检索参考依据列表（JSON数组，nullable 兼容历史数据）'' AFTER ai_response',
    'SELECT ''ai_diagnosis.sources_json already exists'' AS info'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. 新增医疗 RAG 知识库文档表
CREATE TABLE IF NOT EXISTS knowledge_document (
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
