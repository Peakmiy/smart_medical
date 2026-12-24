package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.AdminKnowledgeDocumentRequest;
import com.example.smart_medical_system.dto.AdminKnowledgeSearchTestRequest;
import com.example.smart_medical_system.entity.KnowledgeDocument;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/** 医疗 RAG 知识库文档治理与向量索引同步服务接口。 */
public interface KnowledgeDocumentService {

    Page<KnowledgeDocument> page(int page, int size, String category, String indexStatus, Integer status, String keyword);

    KnowledgeDocument getById(Long id);

    Map<String, Object> getOverviewStats();

    KnowledgeDocument create(AdminKnowledgeDocumentRequest req);

    KnowledgeDocument update(Long id, AdminKnowledgeDocumentRequest req);

    KnowledgeDocument toggleStatus(Long id);

    void delete(Long id);

    KnowledgeDocument uploadFile(MultipartFile file, String title, String category);

    KnowledgeDocument reindexDocument(Long id);

    Map<String, Object> rebuildAllIndex();

    Map<String, Object> searchTest(AdminKnowledgeSearchTestRequest req);

    /** 启动初始化时若知识库表为空，自动导入内置种子知识文档（幂等）。 */
    int importSeedDocumentsIfEmpty();

    /** 管理端一键导入缺失的内置种子知识文档，可选立即重建向量索引。 */
    Map<String, Object> importMissingSeedDocuments(boolean rebuild);

    /** 获取导诊两级缓存（L1 Redis + L2 Chroma）运行统计。 */
    Map<String, Object> getTriageCacheStats();

    /** 手动清空全部导诊缓存并递增知识库版本号。 */
    Map<String, Object> clearTriageCache();
}
