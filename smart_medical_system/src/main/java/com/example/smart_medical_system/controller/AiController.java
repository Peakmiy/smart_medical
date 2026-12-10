package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.service.AiService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {
    private final AiService aiService;

    // ---------- 会话管理 ----------

    /** 新建会话（返回 sessionId + threadId） */
    @PostMapping("/triage/sessions")
    public Result<?> createSession(Authentication auth) {
        return Result.ok(aiService.createSession((Long) auth.getPrincipal()));
    }

    /** 列出当前患者的所有会话 */
    @GetMapping("/triage/sessions")
    public Result<?> listSessions(Authentication auth) {
        return Result.ok(aiService.listSessions((Long) auth.getPrincipal()));
    }

    /** 获取单个会话详情（含全部消息） */
    @GetMapping("/triage/sessions/{id}")
    public Result<?> getSession(@PathVariable Long id, Authentication auth) {
        Map<String, Object> detail = aiService.getSessionDetail(id, (Long) auth.getPrincipal());
        if (detail == null) return Result.fail(404, "会话不存在");
        return Result.ok(detail);
    }

    /** 删除单个会话及其消息 */
    @DeleteMapping("/triage/sessions/{id}")
    public Result<?> deleteSession(@PathVariable Long id, Authentication auth) {
        boolean ok = aiService.deleteSession(id, (Long) auth.getPrincipal());
        return ok ? Result.ok("已删除") : Result.fail(404, "会话不存在");
    }

    /** 清空当前患者的所有会话 */
    @DeleteMapping("/triage/sessions")
    public Result<?> clearSessions(Authentication auth) {
        aiService.clearSessions((Long) auth.getPrincipal());
        return Result.ok("已清空所有会话");
    }

    // ---------- 导诊 ----------

    /** 同步导诊（一次性返回） */
    @PostMapping("/triage")
    public Result<?> triage(Authentication auth, @Valid @RequestBody AiTriageRequest req) {
        return Result.ok(aiService.triage((Long) auth.getPrincipal(), req));
    }

    /** 流式导诊（SSE） */
    @PostMapping("/triage/stream")
    public void triageStream(Authentication auth, @Valid @RequestBody AiTriageRequest req,
                             HttpServletResponse response) {
        aiService.triageStream((Long) auth.getPrincipal(), req, response);
    }
}