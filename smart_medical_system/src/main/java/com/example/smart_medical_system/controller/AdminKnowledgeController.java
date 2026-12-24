package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.AdminKnowledgeDocumentRequest;
import com.example.smart_medical_system.dto.AdminKnowledgeSearchTestRequest;
import com.example.smart_medical_system.service.KnowledgeDocumentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 管理端 RAG 医疗知识库治理控制器（受 Sa-Token /api/admin/** 角色鉴权保护）。 */
@RestController
@RequestMapping("/api/admin/knowledge")
@RequiredArgsConstructor
public class AdminKnowledgeController {

    private final KnowledgeDocumentService knowledgeDocumentService;

    @GetMapping("/stats")
    public Result<?> getStats() {
        return Result.ok(knowledgeDocumentService.getOverviewStats());
    }

    @GetMapping("/documents")
    public Result<?> listDocuments(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   @RequestParam(required = false) String category,
                                   @RequestParam(required = false) String indexStatus,
                                   @RequestParam(required = false) Integer status,
                                   @RequestParam(required = false) String keyword) {
        return Result.ok(knowledgeDocumentService.page(page, size, category, indexStatus, status, keyword));
    }

    @GetMapping("/documents/{id}")
    public Result<?> getDocument(@PathVariable Long id) {
        return Result.ok(knowledgeDocumentService.getById(id));
    }

    @PostMapping("/documents")
    public Result<?> createDocument(@Valid @RequestBody AdminKnowledgeDocumentRequest req) {
        return Result.ok(knowledgeDocumentService.create(req));
    }

    @PostMapping("/documents/upload")
    public Result<?> uploadDocument(@RequestParam("file") MultipartFile file,
                                    @RequestParam String category,
                                    @RequestParam(required = false) String title) {
        return Result.ok(knowledgeDocumentService.uploadFile(file, title, category));
    }

    @PutMapping("/documents/{id}")
    public Result<?> updateDocument(@PathVariable Long id,
                                    @Valid @RequestBody AdminKnowledgeDocumentRequest req) {
        return Result.ok(knowledgeDocumentService.update(id, req));
    }

    @PutMapping("/documents/{id}/status")
    public Result<?> toggleDocumentStatus(@PathVariable Long id) {
        return Result.ok(knowledgeDocumentService.toggleStatus(id));
    }

    @DeleteMapping("/documents/{id}")
    public Result<?> deleteDocument(@PathVariable Long id) {
        knowledgeDocumentService.delete(id);
        return Result.ok();
    }

    @PostMapping("/documents/{id}/reindex")
    public Result<?> reindexDocument(@PathVariable Long id) {
        return Result.ok(knowledgeDocumentService.reindexDocument(id));
    }

    @PostMapping("/rebuild")
    public Result<?> rebuildAllIndex() {
        return Result.ok(knowledgeDocumentService.rebuildAllIndex());
    }

    @PostMapping("/seed")
    public Result<?> importSeedDocuments(@RequestParam(defaultValue = "false") boolean rebuild) {
        return Result.ok(knowledgeDocumentService.importMissingSeedDocuments(rebuild));
    }

    @PostMapping("/search-test")
    public Result<?> searchTest(@Valid @RequestBody AdminKnowledgeSearchTestRequest req) {
        return Result.ok(knowledgeDocumentService.searchTest(req));
    }

    @GetMapping("/cache/stats")
    public Result<?> getTriageCacheStats() {
        return Result.ok(knowledgeDocumentService.getTriageCacheStats());
    }

    @DeleteMapping("/cache")
    public Result<?> clearTriageCache() {
        return Result.ok(knowledgeDocumentService.clearTriageCache());
    }
}
