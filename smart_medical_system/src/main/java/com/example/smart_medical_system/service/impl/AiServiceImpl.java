package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.smart_medical_system.client.LlmClient;
import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.entity.AiDiagnosis;
import com.example.smart_medical_system.entity.AiDiagnosisSession;
import com.example.smart_medical_system.mapper.AiDiagnosisMapper;
import com.example.smart_medical_system.mapper.AiDiagnosisSessionMapper;
import com.example.smart_medical_system.service.AiService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiServiceImpl implements AiService {
    private final AiDiagnosisMapper aiDiagnosisMapper;
    private final AiDiagnosisSessionMapper aiDiagnosisSessionMapper;
    private final LlmClient llmClient;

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
    public boolean deleteSession(Long sessionId, Long patientId) {
        aiDiagnosisMapper.delete(
                new LambdaQueryWrapper<AiDiagnosis>()
                        .eq(AiDiagnosis::getSessionId, sessionId));
        int rows = aiDiagnosisSessionMapper.delete(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getId, sessionId)
                        .eq(AiDiagnosisSession::getPatientId, patientId));
        return rows > 0;
    }

    /** 清空当前患者的所有会话及其消息 */
    @Override
    public void clearSessions(Long patientId) {
        List<AiDiagnosisSession> sessions = aiDiagnosisSessionMapper.selectList(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getPatientId, patientId));
        if (!sessions.isEmpty()) {
            List<Long> ids = sessions.stream().map(AiDiagnosisSession::getId).toList();
            aiDiagnosisMapper.delete(
                    new LambdaQueryWrapper<AiDiagnosis>().in(AiDiagnosis::getSessionId, ids));
        }
        aiDiagnosisSessionMapper.delete(
                new LambdaQueryWrapper<AiDiagnosisSession>()
                        .eq(AiDiagnosisSession::getPatientId, patientId));
    }

    // ---------- 导诊 ----------

    /** 同步导诊（非流式） */
    @Override
    public Map<String, Object> triage(Long patientId, AiTriageRequest req) {
        SessionRef ref = resolveSession(patientId, req.getSessionId());
        String aiContent = llmClient.chat(req.getSymptoms(), ref.session().getThreadId());
        saveMessage(patientId, ref.session(), req.getSymptoms(), aiContent);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", aiContent);
        result.put("sessionId", ref.session().getId());
        result.put("threadId", ref.session().getThreadId());
        return result;
    }

    /** 流式导诊（SSE） */
    @Override
    public void triageStream(Long patientId, AiTriageRequest req, HttpServletResponse response) {
        SessionRef ref = resolveSession(patientId, req.getSessionId());
        String aiContent = llmClient.chatStream(req.getSymptoms(), ref.session().getThreadId(), response);
        saveMessage(patientId, ref.session(), req.getSymptoms(), aiContent);
    }

    // ---------- 内部 ----------

    /** 解析出本次请求应使用的会话：传了 sessionId 则复用，否则新建 */
    private SessionRef resolveSession(Long patientId, Long sessionId) {
        if (sessionId != null) {
            AiDiagnosisSession s = aiDiagnosisSessionMapper.selectOne(
                    new LambdaQueryWrapper<AiDiagnosisSession>()
                            .eq(AiDiagnosisSession::getId, sessionId)
                            .eq(AiDiagnosisSession::getPatientId, patientId)
                            .last("LIMIT 1"));
            if (s == null) {
                throw new IllegalArgumentException("会话不存在或无权访问");
            }
            return new SessionRef(s);
        }
        return new SessionRef(createSession(patientId));
    }

    /** 保存单条问答，更新会话标题与计数 */
    private void saveMessage(Long patientId, AiDiagnosisSession session, String symptoms, String aiContent) {
        if (aiContent == null || aiContent.isBlank()) return;
        AiDiagnosis record = new AiDiagnosis();
        record.setPatientId(patientId);
        record.setSessionId(session.getId());
        record.setSymptomsInput(symptoms);
        record.setAiResponse(aiContent);
        aiDiagnosisMapper.insert(record);

        // 首条消息时把标题设为症状摘要
        if (session.getMessageCount() == null || session.getMessageCount() == 0) {
            String title = symptoms == null ? "新对话"
                    : (symptoms.length() > 30 ? symptoms.substring(0, 30) + "..." : symptoms);
            session.setTitle(title);
        }
        session.setMessageCount((session.getMessageCount() == null ? 0 : session.getMessageCount()) + 1);
        aiDiagnosisSessionMapper.updateById(session);
    }

    private record SessionRef(AiDiagnosisSession session) {}
}