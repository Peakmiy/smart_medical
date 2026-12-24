package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.smart_medical_system.client.LlmClient;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.entity.AiDiagnosis;
import com.example.smart_medical_system.entity.AiDiagnosisSession;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.AiDiagnosisMapper;
import com.example.smart_medical_system.mapper.AiDiagnosisSessionMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.service.AiService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {
    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>();

    static {
        RATE_LIMIT_SCRIPT.setLocation(new ClassPathResource("lua/rate_limit.lua"));
        RATE_LIMIT_SCRIPT.setResultType(Long.class);
    }

    private final AiDiagnosisMapper aiDiagnosisMapper;
    private final AiDiagnosisSessionMapper aiDiagnosisSessionMapper;
    private final PatientMapper patientMapper;
    private final DepartmentCacheService departmentCacheService;
    private final StringRedisTemplate stringRedisTemplate;
    private final LlmClient llmClient;

    @Value("${ai.rate-limit.window-seconds:60}")
    private long rateLimitWindowSeconds;

    @Value("${ai.rate-limit.max-requests:8}")
    private long rateLimitMaxRequests;

    // ---------- 会话管理 ----------

    /** 创建新会话，返回 session（含 threadId） */
    @Override
    public AiDiagnosisSession createSession(Long patientId) {
        AiDiagnosisSession session = new AiDiagnosisSession();
        session.setPatientId(patientId);
        session.setTitle("新对话");
        session.setMessageCount(0);
        session.setThreadId("triage-" + patientId + "-" + UUID.randomUUID().toString().substring(0, 8));
        aiDiagnosisSessionMapper.insert(session);
        log.info("创建导诊会话: patientId={}, sessionId={}, threadId={}",
                patientId, session.getId(), session.getThreadId());
        return session;
    }

    /** 列出当前患者的所有会话（按更新时间倒序） */
    @Override
    public List<AiDiagnosisSession> listSessions(Long patientId) {
        return aiDiagnosisSessionMapper.selectList(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getPatientId, patientId)
                        .orderByDesc(AiDiagnosisSession::getUpdateTime));
    }

    /**
     * 获取单个会话详情（含全部消息）。
     * 返回 null 表示会话不存在或不属于该患者。
     */
    @Override
    public Map<String, Object> getSessionDetail(Long sessionId, Long patientId) {
        AiDiagnosisSession session = aiDiagnosisSessionMapper.selectOne(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getId, sessionId)
                        .eq(AiDiagnosisSession::getPatientId, patientId)
                        .last("LIMIT 1"));
        if (session == null) return null;

        List<AiDiagnosis> messages = aiDiagnosisMapper.selectList(
                new LambdaQueryWrapper<AiDiagnosis>()
                        .eq(AiDiagnosis::getSessionId, sessionId)
                        .orderByAsc(AiDiagnosis::getCreateTime));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("session", session);
        result.put("messages", messages);
        return result;
    }

    /** 删除单个会话及其所有消息 */
    @Override
    @Transactional
    public boolean deleteSession(Long sessionId, Long patientId) {
        AiDiagnosisSession session = aiDiagnosisSessionMapper.selectOne(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getId, sessionId)
                        .eq(AiDiagnosisSession::getPatientId, patientId)
                        .last("LIMIT 1"));
        if (session == null) {
            return false;
        }
        int rows = aiDiagnosisSessionMapper.delete(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getId, sessionId)
                        .eq(AiDiagnosisSession::getPatientId, patientId));
        if (rows <= 0) {
            return false;
        }
        aiDiagnosisMapper.delete(
                new LambdaQueryWrapper<AiDiagnosis>()
                        .eq(AiDiagnosis::getSessionId, sessionId)
                        .eq(AiDiagnosis::getPatientId, patientId));
        llmClient.deleteThread(session.getThreadId());
        return true;
    }

    /** 清空当前患者的所有会话及其消息 */
    @Override
    @Transactional
    public void clearSessions(Long patientId) {
        List<AiDiagnosisSession> sessions = aiDiagnosisSessionMapper.selectList(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getPatientId, patientId));
        if (!sessions.isEmpty()) {
            List<Long> ids = sessions.stream().map(AiDiagnosisSession::getId).toList();
            aiDiagnosisMapper.delete(
                    new LambdaQueryWrapper<AiDiagnosis>()
                            .in(AiDiagnosis::getSessionId, ids)
                            .eq(AiDiagnosis::getPatientId, patientId));
        }
        aiDiagnosisSessionMapper.delete(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getPatientId, patientId));
        for (AiDiagnosisSession s : sessions) {
            llmClient.deleteThread(s.getThreadId());
        }
    }

    // ---------- 导诊 ----------

    /** 同步导诊（非流式） */
    @Override
    public Map<String, Object> triage(Long patientId, AiTriageRequest req) {
        checkTriageRateLimit(patientId);
        SessionRef ref = resolveSession(patientId, req.getSessionId());
        List<Department> departments = departmentCacheService.getAllDepartments();
        String patientName = resolvePatientName(patientId);
        LlmClient.ChatResult chatResult = llmClient.chatWithSources(
                req.getSymptoms(), ref.session().getThreadId(), departments, patientId, patientName);
        String aiContent = chatResult != null ? chatResult.content() : null;
        String sourcesJson = chatResult != null ? chatResult.sourcesJson() : null;
        saveMessage(patientId, ref.session(), req.getSymptoms(), aiContent, sourcesJson);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", aiContent);
        result.put("sourcesJson", sourcesJson);
        result.put("sessionId", ref.session().getId());
        result.put("threadId", ref.session().getThreadId());
        return result;
    }

    /** 流式导诊（SSE 异步响应式转发：同步完成前置校验后立即释放 Tomcat 线程） */
    @Override
    public SseEmitter triageStream(Long patientId, AiTriageRequest req) {
        checkTriageRateLimit(patientId);
        SessionRef ref = resolveSession(patientId, req.getSessionId());
        List<Department> departments = departmentCacheService.getAllDepartments();
        String patientName = resolvePatientName(patientId);
        AiDiagnosisSession session = ref.session();
        String symptoms = req.getSymptoms();
        return llmClient.chatStreamWithSources(
                symptoms,
                session.getThreadId(),
                departments,
                patientId,
                patientName,
                (aiContent, sourcesJson) -> saveMessage(patientId, session, symptoms, aiContent, sourcesJson)
        );
    }

    // ---------- 内部 ----------

    /** 查询当前登录患者真实姓名（未设置实名时返回 null，由 Agent 兜底为“当前登录账号”） */
    private String resolvePatientName(Long patientId) {
        if (patientId == null) {
            return null;
        }
        Patient patient = patientMapper.selectById(patientId);
        if (patient == null || patient.getName() == null || patient.getName().isBlank()) {
            return null;
        }
        return patient.getName().trim();
    }

    /** 基于 Redis 原子计数对单个患者的 AI 导诊请求限流（Redis 异常时降级放行） */
    private void checkTriageRateLimit(Long patientId) {
        if (patientId == null || rateLimitMaxRequests <= 0 || rateLimitWindowSeconds <= 0) {
            return;
        }
        String key = RedisContents.AI_TRIAGE_RATE_LIMIT_KEY + patientId;
        Long count;
        try {
            count = stringRedisTemplate.execute(
                    RATE_LIMIT_SCRIPT,
                    Collections.singletonList(key),
                    String.valueOf(rateLimitWindowSeconds)
            );
        } catch (Exception e) {
            log.warn("AI 导诊限流读取 Redis 失败，已降级放行: patientId={}, err={}", patientId, e.getMessage());
            return;
        }
        if (count != null && count > rateLimitMaxRequests) {
            throw new BusinessException(
                    ErrorCode.TOO_MANY_REQUESTS,
                    "AI 导诊请求过于频繁，请稍后再试（每 " + rateLimitWindowSeconds + " 秒最多 " + rateLimitMaxRequests + " 次）"
            );
        }
    }

    /** 解析出本次请求应使用的会话：传了 sessionId 则复用，否则新建 */
    private SessionRef resolveSession(Long patientId, Long sessionId) {
        if (sessionId != null) {
            AiDiagnosisSession s = aiDiagnosisSessionMapper.selectOne(
                    new LambdaQueryWrapper<AiDiagnosisSession>()
                            .eq(AiDiagnosisSession::getId, sessionId)
                            .eq(AiDiagnosisSession::getPatientId, patientId)
                            .last("LIMIT 1"));
            if (s == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "会话不存在或无权访问");
            }
            return new SessionRef(s);
        }
        return new SessionRef(createSession(patientId));
    }

    /** 保存单条问答（含可选 RAG 参考依据），更新会话标题与计数 */
    private void saveMessage(Long patientId, AiDiagnosisSession session, String symptoms,
                             String aiContent, String sourcesJson) {
        if (aiContent == null || aiContent.isBlank()) return;
        AiDiagnosis record = new AiDiagnosis();
        record.setPatientId(patientId);
        record.setSessionId(session.getId());
        record.setSymptomsInput(symptoms);
        record.setAiResponse(aiContent);
        if (sourcesJson != null && !sourcesJson.isBlank()) {
            record.setSourcesJson(sourcesJson);
        }
        aiDiagnosisMapper.insert(record);

        String title = symptoms == null ? "新对话"
                : (symptoms.length() > 30 ? symptoms.substring(0, 30) + "..." : symptoms);
        LambdaUpdateWrapper<AiDiagnosisSession> uw = new LambdaUpdateWrapper<AiDiagnosisSession>()
                .eq(AiDiagnosisSession::getId, session.getId())
                .eq(AiDiagnosisSession::getPatientId, patientId)
                .setSql("message_count = COALESCE(message_count, 0) + 1")
                .set(AiDiagnosisSession::getUpdateTime, LocalDateTime.now());
        if (session.getMessageCount() == null || session.getMessageCount() == 0) {
            uw.set(AiDiagnosisSession::getTitle, title);
        }
        aiDiagnosisSessionMapper.update(null, uw);
    }

    private record SessionRef(AiDiagnosisSession session) {}
}