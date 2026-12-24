package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.client.LlmClient;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.AdminKnowledgeDocumentRequest;
import com.example.smart_medical_system.dto.AdminKnowledgeSearchTestRequest;
import com.example.smart_medical_system.entity.KnowledgeDocument;
import com.example.smart_medical_system.enums.KnowledgeCategory;
import com.example.smart_medical_system.enums.KnowledgeIndexStatus;
import com.example.smart_medical_system.mapper.KnowledgeDocumentMapper;
import com.example.smart_medical_system.service.KnowledgeDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeDocumentServiceImpl implements KnowledgeDocumentService {

    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;
    private static final int MAX_ERROR_LENGTH = 480;

    private final KnowledgeDocumentMapper knowledgeDocumentMapper;
    private final LlmClient llmClient;

    @Override
    public Page<KnowledgeDocument> page(int page, int size, String category, String indexStatus,
                                        Integer status, String keyword) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);

        LambdaQueryWrapper<KnowledgeDocument> qw = new LambdaQueryWrapper<>();
        if (category != null && !category.isBlank()) {
            KnowledgeCategory cat = KnowledgeCategory.fromCode(category)
                    .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "无效的知识库分类：" + category));
            qw.eq(KnowledgeDocument::getCategory, cat.getCode());
        }
        if (indexStatus != null && !indexStatus.isBlank()) {
            KnowledgeIndexStatus st = KnowledgeIndexStatus.fromCode(indexStatus)
                    .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "无效的索引状态：" + indexStatus));
            qw.eq(KnowledgeDocument::getIndexStatus, st.getCode());
        }
        if (status != null) {
            qw.eq(KnowledgeDocument::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(KnowledgeDocument::getTitle, kw)
                    .or().like(KnowledgeDocument::getSource, kw)
                    .or().like(KnowledgeDocument::getContent, kw));
        }
        qw.orderByDesc(KnowledgeDocument::getUpdateTime).orderByDesc(KnowledgeDocument::getId);

        Page<KnowledgeDocument> result = knowledgeDocumentMapper.selectPage(new Page<>(safePage, safeSize), qw);
        // 列表接口返回摘要长度正文以减轻前端表格负载，详情编辑通过 getById 获取完整正文
        return result;
    }

    @Override
    public KnowledgeDocument getById(Long id) {
        KnowledgeDocument doc = knowledgeDocumentMapper.selectById(id);
        if (doc == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "知识库文档不存在");
        }
        return doc;
    }

    @Override
    public Map<String, Object> getOverviewStats() {
        List<KnowledgeDocument> allDocs = knowledgeDocumentMapper.selectList(null);

        long totalDocs = allDocs.size();
        long enabledDocs = allDocs.stream().filter(d -> Integer.valueOf(1).equals(d.getStatus())).count();
        long indexedDocs = allDocs.stream().filter(d -> KnowledgeIndexStatus.INDEXED.getCode().equals(d.getIndexStatus())).count();
        long pendingDocs = allDocs.stream().filter(d -> KnowledgeIndexStatus.PENDING.getCode().equals(d.getIndexStatus())).count();
        long failedDocs = allDocs.stream().filter(d -> KnowledgeIndexStatus.FAILED.getCode().equals(d.getIndexStatus())).count();
        int totalChunksInDb = allDocs.stream()
                .filter(d -> Integer.valueOf(1).equals(d.getStatus()))
                .mapToInt(d -> d.getChunkCount() == null ? 0 : d.getChunkCount())
                .sum();

        Map<String, Long> categoryCounts = new LinkedHashMap<>();
        for (KnowledgeCategory cat : KnowledgeCategory.values()) {
            long cnt = allDocs.stream().filter(d -> cat.getCode().equals(d.getCategory())).count();
            categoryCounts.put(cat.getCode(), cnt);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalDocuments", totalDocs);
        result.put("enabledDocuments", enabledDocs);
        result.put("indexedDocuments", indexedDocs);
        result.put("pendingDocuments", pendingDocs);
        result.put("failedDocuments", failedDocs);
        result.put("totalChunksInDb", totalChunksInDb);
        result.put("categoryCounts", categoryCounts);

        try {
            Map<String, Object> vectorStats = llmClient.getKnowledgeStats();
            result.put("agentOnline", true);
            result.put("vectorStore", vectorStats);
            result.put("triageCache", vectorStats != null ? vectorStats.get("triage_cache") : null);
        } catch (Exception ex) {
            log.warn("获取 Python Chroma 向量库状态失败（已降级展示 MySQL 统计）: {}", ex.getMessage());
            result.put("agentOnline", false);
            result.put("agentError", ex.getMessage());
            result.put("vectorStore", null);
            result.put("triageCache", null);
        }
        return result;
    }

    @Override
    public KnowledgeDocument create(AdminKnowledgeDocumentRequest req) {
        KnowledgeCategory category = parseRequiredCategory(req.getCategory());
        KnowledgeDocument doc = new KnowledgeDocument();
        doc.setTitle(req.getTitle().trim());
        doc.setCategory(category.getCode());
        doc.setSource(normalizeSource(req.getSource()));
        doc.setContent(req.getContent().trim());
        doc.setStatus(req.getStatus() == null || req.getStatus() == 1 ? 1 : 0);
        doc.setChunkCount(0);
        doc.setIndexStatus(KnowledgeIndexStatus.PENDING.getCode());
        doc.setIndexError(null);
        knowledgeDocumentMapper.insert(doc);

        if (Integer.valueOf(1).equals(doc.getStatus())) {
            syncSingleDocumentToChroma(doc);
        }
        return doc;
    }

    @Override
    public KnowledgeDocument update(Long id, AdminKnowledgeDocumentRequest req) {
        KnowledgeDocument existing = getById(id);
        KnowledgeCategory category = parseRequiredCategory(req.getCategory());

        existing.setTitle(req.getTitle().trim());
        existing.setCategory(category.getCode());
        existing.setSource(normalizeSource(req.getSource()));
        existing.setContent(req.getContent().trim());
        if (req.getStatus() != null) {
            existing.setStatus(req.getStatus() == 1 ? 1 : 0);
        }
        existing.setIndexStatus(KnowledgeIndexStatus.PENDING.getCode());
        existing.setIndexError(null);
        knowledgeDocumentMapper.updateById(existing);

        if (Integer.valueOf(1).equals(existing.getStatus())) {
            syncSingleDocumentToChroma(existing);
        } else {
            removeFromChromaBestEffort(existing);
        }
        return existing;
    }

    @Override
    public KnowledgeDocument toggleStatus(Long id) {
        KnowledgeDocument doc = getById(id);
        int nextStatus = Integer.valueOf(1).equals(doc.getStatus()) ? 0 : 1;
        doc.setStatus(nextStatus);
        doc.setIndexError(null);
        if (nextStatus == 0) {
            doc.setChunkCount(0);
            doc.setIndexStatus(KnowledgeIndexStatus.PENDING.getCode());
        }
        knowledgeDocumentMapper.updateById(doc);

        if (nextStatus == 1) {
            syncSingleDocumentToChroma(doc);
        } else {
            removeFromChromaBestEffort(doc);
        }
        return doc;
    }

    @Override
    public void delete(Long id) {
        KnowledgeDocument doc = getById(id);
        knowledgeDocumentMapper.deleteById(id);
        try {
            llmClient.deleteKnowledgeDocument(doc.getId());
        } catch (Exception ex) {
            log.warn("删除 Chroma 向量切片失败（MySQL 已删除，可在管理端重建索引校准）: docId={}, err={}",
                    doc.getId(), ex.getMessage());
        }
    }

    @Override
    public KnowledgeDocument uploadFile(MultipartFile file, String title, String category) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择要上传的知识库文件");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单个知识库文件大小不能超过 5MB");
        }
        KnowledgeCategory validCategory = parseRequiredCategory(category);

        String originalName = file.getOriginalFilename() == null ? "document.txt" : file.getOriginalFilename().trim();
        String lower = originalName.toLowerCase(Locale.ROOT);
        String content;
        try {
            if (lower.endsWith(".md") || lower.endsWith(".txt")) {
                content = new String(file.getBytes(), StandardCharsets.UTF_8);
            } else if (lower.endsWith(".pdf")) {
                content = llmClient.parseKnowledgePdf(originalName, file.getBytes());
            } else {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持上传 .md、.txt 或 .pdf 格式文件");
            }
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取上传文件失败：" + ex.getMessage());
        }

        String cleanedContent = content == null ? "" : content.trim();
        if (cleanedContent.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传的文件内容为空");
        }

        String resolvedTitle = (title != null && !title.isBlank())
                ? title.trim()
                : deriveTitle(originalName, cleanedContent);

        AdminKnowledgeDocumentRequest req = new AdminKnowledgeDocumentRequest();
        req.setTitle(resolvedTitle);
        req.setCategory(validCategory.getCode());
        req.setSource(originalName);
        req.setContent(cleanedContent);
        req.setStatus(1);
        return create(req);
    }

    @Override
    public KnowledgeDocument reindexDocument(Long id) {
        KnowledgeDocument doc = getById(id);
        if (!Integer.valueOf(1).equals(doc.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已停用的文档无法单独构建索引，请先启用");
        }
        syncSingleDocumentToChroma(doc);
        return doc;
    }

    @Override
    public Map<String, Object> rebuildAllIndex() {
        List<KnowledgeDocument> enabledDocs = knowledgeDocumentMapper.selectList(
                new LambdaQueryWrapper<KnowledgeDocument>()
                        .eq(KnowledgeDocument::getStatus, 1)
                        .orderByAsc(KnowledgeDocument::getId)
        );

        List<Map<String, Object>> payload = new ArrayList<>(enabledDocs.size());
        for (KnowledgeDocument doc : enabledDocs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("doc_id", doc.getId());
            item.put("title", doc.getTitle());
            item.put("category", doc.getCategory());
            item.put("content", doc.getContent());
            item.put("source", doc.getSource());
            payload.add(item);
        }

        Map<String, Object> agentResp = llmClient.rebuildKnowledgeIndex(payload);
        Map<Long, KnowledgeDocument> docMap = enabledDocs.stream()
                .collect(Collectors.toMap(KnowledgeDocument::getId, d -> d, (a, b) -> a));

        LocalDateTime now = LocalDateTime.now();
        Object rawResults = agentResp != null ? agentResp.get("results") : null;
        if (rawResults instanceof List<?> resultList) {
            for (Object obj : resultList) {
                if (!(obj instanceof Map<?, ?> row)) continue;
                Long docId = parseLong(row.get("doc_id"));
                KnowledgeDocument doc = docId != null ? docMap.get(docId) : null;
                if (doc == null) continue;

                boolean success = Boolean.TRUE.equals(row.get("success"));
                if (success) {
                    doc.setChunkCount(parseInt(row.get("chunk_count")));
                    doc.setIndexStatus(KnowledgeIndexStatus.INDEXED.getCode());
                    doc.setIndexError(null);
                    doc.setLastIndexedTime(now);
                } else {
                    doc.setChunkCount(0);
                    doc.setIndexStatus(KnowledgeIndexStatus.FAILED.getCode());
                    doc.setIndexError(truncateError(row.get("error") == null ? "向量索引构建失败" : row.get("error").toString()));
                }
                knowledgeDocumentMapper.updateById(doc);
            }
        }

        // 将停用文档明确重置为待索引状态
        List<KnowledgeDocument> disabledDocs = knowledgeDocumentMapper.selectList(
                new LambdaQueryWrapper<KnowledgeDocument>().eq(KnowledgeDocument::getStatus, 0)
        );
        for (KnowledgeDocument d : disabledDocs) {
            if (!Integer.valueOf(0).equals(d.getChunkCount())
                    || !KnowledgeIndexStatus.PENDING.getCode().equals(d.getIndexStatus())) {
                d.setChunkCount(0);
                d.setIndexStatus(KnowledgeIndexStatus.PENDING.getCode());
                d.setIndexError(null);
                knowledgeDocumentMapper.updateById(d);
            }
        }

        return agentResp != null ? agentResp : Map.of("total_documents", enabledDocs.size());
    }

    @Override
    public Map<String, Object> searchTest(AdminKnowledgeSearchTestRequest req) {
        String category = null;
        if (req.getCategory() != null && !req.getCategory().isBlank()) {
            category = parseRequiredCategory(req.getCategory()).getCode();
        }
        int topK = req.getTopK() == null ? 4 : Math.min(Math.max(req.getTopK(), 1), 12);
        double minScore = req.getMinScore() == null ? 0.35 : Math.min(Math.max(req.getMinScore(), 0.0), 1.0);
        return llmClient.searchKnowledgeTest(req.getQuery().trim(), category, topK, minScore);
    }

    @Override
    public int importSeedDocumentsIfEmpty() {
        Long count = knowledgeDocumentMapper.selectCount(null);
        if (count != null && count > 0) {
            return 0;
        }
        return doImportSeedDocuments(Set.of());
    }

    @Override
    public Map<String, Object> importMissingSeedDocuments(boolean rebuild) {
        Set<String> existingSources = knowledgeDocumentMapper.selectList(null).stream()
                .map(KnowledgeDocument::getSource)
                .filter(s -> s != null && !s.isBlank())
                .collect(Collectors.toSet());

        int imported = doImportSeedDocuments(existingSources);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("importedCount", imported);
        if (rebuild) {
            result.put("rebuild", rebuildAllIndex());
        }
        return result;
    }

    @Override
    public Map<String, Object> getTriageCacheStats() {
        return llmClient.getTriageCacheStats();
    }

    @Override
    public Map<String, Object> clearTriageCache() {
        return llmClient.clearTriageCache();
    }

    // ---------- 内部辅助 ----------

    private int doImportSeedDocuments(Set<String> existingSources) {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        int imported = 0;

        Map<String, KnowledgeCategory> folderMapping = new LinkedHashMap<>();
        folderMapping.put("triage_guide", KnowledgeCategory.TRIAGE_GUIDE);
        folderMapping.put("drug_manual", KnowledgeCategory.DRUG_MANUAL);
        folderMapping.put("hospital_guide", KnowledgeCategory.HOSPITAL_GUIDE);

        for (Map.Entry<String, KnowledgeCategory> entry : folderMapping.entrySet()) {
            String folder = entry.getKey();
            KnowledgeCategory category = entry.getValue();
            try {
                Resource[] resources = resolver.getResources("classpath*:knowledge/" + folder + "/*.md");
                Arrays.sort(resources, Comparator.comparing(r -> r.getFilename() == null ? "" : r.getFilename()));
                for (Resource resource : resources) {
                    String filename = resource.getFilename();
                    if (filename == null || filename.isBlank()) continue;
                    String sourceKey = folder + "/" + filename;
                    if (existingSources.contains(sourceKey)) continue;

                    String content = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                    if (content.isEmpty()) continue;

                    KnowledgeDocument doc = new KnowledgeDocument();
                    doc.setTitle(deriveTitle(filename, content));
                    doc.setCategory(category.getCode());
                    doc.setSource(sourceKey);
                    doc.setContent(content);
                    doc.setChunkCount(0);
                    doc.setIndexStatus(KnowledgeIndexStatus.PENDING.getCode());
                    doc.setIndexError(null);
                    doc.setStatus(1);
                    knowledgeDocumentMapper.insert(doc);
                    imported++;
                }
            } catch (IOException ex) {
                log.warn("扫描内置知识库种子目录失败: folder={}, err={}", folder, ex.getMessage());
            }
        }
        if (imported > 0) {
            log.info("成功导入 {} 篇内置医疗 RAG 种子知识文档（待在管理端一键重建或自动同步至 Chroma）", imported);
        }
        return imported;
    }

    private void syncSingleDocumentToChroma(KnowledgeDocument doc) {
        try {
            Map<String, Object> resp = llmClient.upsertKnowledgeDocument(
                    doc.getId(),
                    doc.getTitle(),
                    doc.getCategory(),
                    doc.getContent(),
                    doc.getSource()
            );
            int chunkCount = resp != null ? parseInt(resp.get("chunk_count")) : 0;
            doc.setChunkCount(chunkCount);
            doc.setIndexStatus(KnowledgeIndexStatus.INDEXED.getCode());
            doc.setIndexError(null);
            doc.setLastIndexedTime(LocalDateTime.now());
        } catch (Exception ex) {
            log.warn("单篇知识库文档向量化同步失败: docId={}, err={}", doc.getId(), ex.getMessage());
            doc.setChunkCount(0);
            doc.setIndexStatus(KnowledgeIndexStatus.FAILED.getCode());
            doc.setIndexError(truncateError(ex.getMessage()));
        }
        knowledgeDocumentMapper.updateById(doc);
    }

    private void removeFromChromaBestEffort(KnowledgeDocument doc) {
        try {
            llmClient.deleteKnowledgeDocument(doc.getId());
        } catch (Exception ex) {
            log.warn("停用文档时清理 Chroma 切片失败（已忽略）: docId={}, err={}", doc.getId(), ex.getMessage());
        }
    }

    private KnowledgeCategory parseRequiredCategory(String raw) {
        return KnowledgeCategory.fromCode(raw)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "无效的知识库分类，支持：TRIAGE_GUIDE / DRUG_MANUAL / HOSPITAL_GUIDE"
                ));
    }

    private String normalizeSource(String source) {
        if (source == null || source.isBlank()) {
            return "管理端在线录入";
        }
        return source.trim();
    }

    private String deriveTitle(String filename, String content) {
        for (String line : content.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ")) {
                String heading = trimmed.substring(2).trim();
                if (!heading.isEmpty()) {
                    return heading.length() > 200 ? heading.substring(0, 200) : heading;
                }
            }
        }
        String base = filename.replaceFirst("\\.[^.]+$", "").replaceFirst("^\\d+[-_\\s]+", "").trim();
        if (base.isEmpty()) {
            base = filename;
        }
        return base.length() > 200 ? base.substring(0, 200) : base;
    }

    private String truncateError(String err) {
        if (err == null || err.isBlank()) {
            return "索引同步异常";
        }
        String cleaned = err.trim();
        return cleaned.length() <= MAX_ERROR_LENGTH ? cleaned : cleaned.substring(0, MAX_ERROR_LENGTH);
    }

    private Long parseLong(Object val) {
        if (val instanceof Number n) return n.longValue();
        if (val == null) return null;
        try {
            return Long.parseLong(val.toString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private int parseInt(Object val) {
        if (val instanceof Number n) return n.intValue();
        if (val == null) return 0;
        try {
            return Integer.parseInt(val.toString().trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
