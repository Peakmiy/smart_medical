package com.example.smart_medical_system.service;

import com.example.smart_medical_system.dto.AiTriageRequest;
import com.example.smart_medical_system.entity.AiDiagnosisSession;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;
import java.util.Map;

public interface AiService {
    // ---------- 会话管理 ----------
    AiDiagnosisSession createSession(Long patientId);

    List<AiDiagnosisSession> listSessions(Long patientId);

    Map<String, Object> getSessionDetail(Long sessionId, Long patientId);

    boolean deleteSession(Long sessionId, Long patientId);

    void clearSessions(Long patientId);

    // ---------- 导诊 ----------
    Map<String, Object> triage(Long patientId, AiTriageRequest req);

    void triageStream(Long patientId, AiTriageRequest req, HttpServletResponse response);
}