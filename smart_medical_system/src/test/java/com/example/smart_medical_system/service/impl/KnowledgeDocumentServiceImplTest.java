package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.client.LlmClient;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.dto.AdminKnowledgeDocumentRequest;
import com.example.smart_medical_system.entity.KnowledgeDocument;
import com.example.smart_medical_system.enums.KnowledgeCategory;
import com.example.smart_medical_system.enums.KnowledgeIndexStatus;
import com.example.smart_medical_system.mapper.KnowledgeDocumentMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeDocumentServiceImplTest {

    @Mock
    private KnowledgeDocumentMapper knowledgeDocumentMapper;
    @Mock
    private LlmClient llmClient;

    @InjectMocks
    private KnowledgeDocumentServiceImpl service;

    @BeforeAll
    static void initMyBatisPlusMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, KnowledgeDocument.class);
    }

    @Test
    void create_syncsEnabledDocumentAndMarksIndexed() {
        doAnswer(inv -> {
            KnowledgeDocument doc = inv.getArgument(0);
            doc.setId(10L);
            return 1;
        }).when(knowledgeDocumentMapper).insert(any(KnowledgeDocument.class));

        when(llmClient.upsertKnowledgeDocument(eq(10L), eq("甲硝唑用药须知"), eq("DRUG_MANUAL"), any(), any()))
                .thenReturn(Map.of("doc_id", 10, "chunk_count", 3));

        AdminKnowledgeDocumentRequest req = new AdminKnowledgeDocumentRequest();
        req.setTitle("甲硝唑用药须知");
        req.setCategory("DRUG_MANUAL");
        req.setContent("## 甲硝唑\n服药期间严禁饮酒。");
        req.setStatus(1);

        KnowledgeDocument created = service.create(req);

        assertEquals(10L, created.getId());
        assertEquals(KnowledgeIndexStatus.INDEXED.getCode(), created.getIndexStatus());
        assertEquals(3, created.getChunkCount());
        assertNull(created.getIndexError());
        assertNotNull(created.getLastIndexedTime());
        verify(knowledgeDocumentMapper).updateById(created);
    }

    @Test
    void create_recordsFailedIndexStatusWithoutLosingMySqlDocument() {
        doAnswer(inv -> {
            KnowledgeDocument doc = inv.getArgument(0);
            doc.setId(11L);
            return 1;
        }).when(knowledgeDocumentMapper).insert(any(KnowledgeDocument.class));

        when(llmClient.upsertKnowledgeDocument(eq(11L), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("EMBEDDING_API_KEY 未配置"));

        AdminKnowledgeDocumentRequest req = new AdminKnowledgeDocumentRequest();
        req.setTitle("测试文档");
        req.setCategory("HOSPITAL_GUIDE");
        req.setContent("测试内容");
        req.setStatus(1);

        KnowledgeDocument created = service.create(req);

        assertEquals(KnowledgeIndexStatus.FAILED.getCode(), created.getIndexStatus());
        assertEquals(0, created.getChunkCount());
        assertTrue(created.getIndexError().contains("EMBEDDING_API_KEY"));
    }

    @Test
    void uploadFile_supportsMarkdownAndPdfAndRejectsUnsupportedExtensions() {
        doAnswer(inv -> {
            KnowledgeDocument doc = inv.getArgument(0);
            doc.setId(20L);
            return 1;
        }).when(knowledgeDocumentMapper).insert(any(KnowledgeDocument.class));
        when(llmClient.upsertKnowledgeDocument(eq(20L), any(), any(), any(), any()))
                .thenReturn(Map.of("doc_id", 20, "chunk_count", 2));

        MockMultipartFile mdFile = new MockMultipartFile(
                "file", "01-胃镜准备.md", "text/markdown",
                "# 胃镜检查前准备\n禁食8小时、禁水4小时。".getBytes(StandardCharsets.UTF_8)
        );
        KnowledgeDocument mdDoc = service.uploadFile(mdFile, null, KnowledgeCategory.HOSPITAL_GUIDE.getCode());
        assertEquals("胃镜检查前准备", mdDoc.getTitle());
        assertEquals("01-胃镜准备.md", mdDoc.getSource());

        when(llmClient.parseKnowledgePdf(eq("guideline.pdf"), any()))
                .thenReturn("# 临床分诊指南\n突发胸痛立即急诊。");
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "guideline.pdf", "application/pdf",
                "%PDF-1.4 fake".getBytes(StandardCharsets.UTF_8)
        );
        KnowledgeDocument pdfDoc = service.uploadFile(pdfFile, null, KnowledgeCategory.TRIAGE_GUIDE.getCode());
        assertEquals("临床分诊指南", pdfDoc.getTitle());

        MockMultipartFile badFile = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream",
                "binary".getBytes(StandardCharsets.UTF_8)
        );
        assertThrows(BusinessException.class,
                () -> service.uploadFile(badFile, "bad", KnowledgeCategory.HOSPITAL_GUIDE.getCode()));
    }

    @Test
    void toggleStatus_disablingRemovesFromChromaAndResetsChunks() {
        KnowledgeDocument doc = new KnowledgeDocument();
        doc.setId(30L);
        doc.setTitle("旧规则");
        doc.setCategory("HOSPITAL_GUIDE");
        doc.setContent("旧内容");
        doc.setStatus(1);
        doc.setChunkCount(4);
        doc.setIndexStatus(KnowledgeIndexStatus.INDEXED.getCode());

        when(knowledgeDocumentMapper.selectById(30L)).thenReturn(doc);

        KnowledgeDocument updated = service.toggleStatus(30L);

        assertEquals(0, updated.getStatus());
        assertEquals(0, updated.getChunkCount());
        assertEquals(KnowledgeIndexStatus.PENDING.getCode(), updated.getIndexStatus());
        verify(llmClient).deleteKnowledgeDocument(30L);
        verify(llmClient, never()).upsertKnowledgeDocument(any(), any(), any(), any(), any());
    }

    @Test
    void rebuildAllIndex_updatesPerDocumentIndexStatusFromAgentResponse() {
        KnowledgeDocument d1 = new KnowledgeDocument();
        d1.setId(1L);
        d1.setTitle("文档1");
        d1.setCategory("DRUG_MANUAL");
        d1.setContent("内容1");
        d1.setStatus(1);

        KnowledgeDocument d2 = new KnowledgeDocument();
        d2.setId(2L);
        d2.setTitle("文档2");
        d2.setCategory("HOSPITAL_GUIDE");
        d2.setContent("内容2");
        d2.setStatus(1);

        when(knowledgeDocumentMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(d1, d2))
                .thenReturn(List.of());

        when(llmClient.rebuildKnowledgeIndex(anyList())).thenReturn(Map.of(
                "total_documents", 2,
                "success_count", 1,
                "failed_count", 1,
                "total_chunks", 5,
                "results", List.of(
                        Map.of("doc_id", 1, "success", true, "chunk_count", 5),
                        Map.of("doc_id", 2, "success", false, "chunk_count", 0, "error", "rate limit")
                )
        ));

        Map<String, Object> summary = service.rebuildAllIndex();

        assertEquals(1, summary.get("success_count"));
        assertEquals(KnowledgeIndexStatus.INDEXED.getCode(), d1.getIndexStatus());
        assertEquals(5, d1.getChunkCount());
        assertEquals(KnowledgeIndexStatus.FAILED.getCode(), d2.getIndexStatus());
        assertEquals("rate limit", d2.getIndexError());
    }

    @Test
    void triageCacheStatsAndClear_delegateToLlmClientAndExposeInOverview() {
        Map<String, Object> cacheStats = Map.of("enabled", true, "l1_hits", 4, "l2_hits", 2, "kb_version", 3);
        when(knowledgeDocumentMapper.selectList(null)).thenReturn(List.of());
        when(llmClient.getKnowledgeStats()).thenReturn(Map.of("total_chunks", 12, "triage_cache", cacheStats));
        when(llmClient.getTriageCacheStats()).thenReturn(cacheStats);
        when(llmClient.clearTriageCache()).thenReturn(Map.of("kb_version", 4, "cleared_l1", 3, "cleared_l2", 2));

        Map<String, Object> overview = service.getOverviewStats();
        assertEquals(Boolean.TRUE, overview.get("agentOnline"));
        assertEquals(cacheStats, overview.get("triageCache"));

        assertEquals(cacheStats, service.getTriageCacheStats());
        assertEquals(4, service.clearTriageCache().get("kb_version"));
        verify(llmClient).getTriageCacheStats();
        verify(llmClient).clearTriageCache();
    }
}
