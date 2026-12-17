package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.service.AiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {
    private final AiService aiService;

    // ---------- 会话管理 ----------

    /** 新建会话（返回 sessionId + threadId） */
    @PostMapping("/triage/sessions")
    public Result<?> createSession() {
        return Result.ok(aiService.createSession(AuthContext.getCurrentUserId()));
    }

    /** 列出当前患者的所有会话 */
    @GetMapping("/triage/sessions")
    public Result<?> listSessions() {
        return Result.ok(aiService.listSessions(AuthContext.getCurrentUserId()));
    }

    /** 获取单个会话详情（含全部消息） */
    @GetMapping("/triage/sessions/{id}")
    public Result<?> getSession(@PathVariable Long id) {
        Map<String, Object> detail = aiService.getSessionDetail(id, AuthContext.getCurrentUserId());
        if (detail == null) return Result.fail(404, "会话不存在");
        return Result.ok(detail);
    }

    /** 删除单个会话及其消息 */
    @DeleteMapping("/triage/sessions/{id}")
    public Result<?> deleteSession(@PathVariable Long id) {
        boolean ok = aiService.deleteSession(id, AuthContext.getCurrentUserId());
        return ok ? Result.ok("已删除") : Result.fail(404, "会话不存在");
    }

    /** 清空当前患者的所有会话 */
    @DeleteMapping("/triage/sessions")
    public Result<?> clearSessions() {
        aiService.clearSessions(AuthContext.getCurrentUserId());
        return Result.ok("已清空所有会话");
    }

    // ---------- 导诊 ----------

    /** 同步导诊（一次性返回） */
    @PostMapping("/triage")
    public Result<?> triage(@Valid @RequestBody AiTriageRequest req) {
        return Result.ok(aiService.triage(AuthContext.getCurrentUserId(), req));
    }

    /** 流式导诊（SSE 异步响应式转发） */
    @PostMapping("/triage/stream")
    public ResponseEntity<SseEmitter> triageStream(@Valid @RequestBody AiTriageRequest req) {
        SseEmitter emitter = aiService.triageStream(AuthContext.getCurrentUserId(), req);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .header("X-Accel-Buffering", "no")
                .contentType(new MediaType("text", "event-stream", java.nio.charset.StandardCharsets.UTF_8))
                .body(emitter);
    }
}