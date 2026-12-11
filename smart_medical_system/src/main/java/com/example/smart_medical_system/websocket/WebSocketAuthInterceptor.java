package com.example.smart_medical_system.websocket;

import cn.dev33.satoken.stp.StpUtil;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class WebSocketAuthInterceptor implements HandshakeInterceptor {

    private final ConsultationMapper consultationMapper;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String token = extractToken(request.getURI().getQuery());
        if (token == null || token.isBlank()) {
            return false;
        }
        Object loginId = StpUtil.getLoginIdByToken(token);
        AuthContext.Principal principal = AuthContext.parseLoginId(loginId);
        if (principal == null) {
            return false;
        }
        // 校验活跃超时（-2 表示已超时失效）
        long activeTimeout = StpUtil.getStpLogic().getTokenActiveTimeoutByToken(token);
        if (activeTimeout == -2L) {
            return false;
        }

        // 校验问诊房间存在且当前用户为该问诊的当事患者或接诊医生
        Long consultationId = extractConsultationId(request.getURI().getPath());
        if (consultationId == null) {
            return false;
        }
        Consultation consultation = consultationMapper.selectById(consultationId);
        if (consultation == null) {
            return false;
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(principal.role()) && principal.userId().equals(consultation.getPatientId()))
                || (AuthContext.ROLE_DOCTOR.equals(principal.role()) && principal.userId().equals(consultation.getDoctorId()));
        if (!authorized) {
            return false;
        }

        attributes.put("userId", principal.userId());
        attributes.put("role", principal.role());
        attributes.put("consultationId", consultationId);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler wsHandler, Exception ex) {}

    private Long extractConsultationId(String path) {
        if (path == null || path.isBlank()) return null;
        int idx = path.lastIndexOf('/');
        if (idx < 0 || idx == path.length() - 1) return null;
        try {
            return Long.parseLong(path.substring(idx + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String extractToken(String query) {
        if (query == null || query.isBlank()) return null;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = pair.substring(0, eq);
            if ("token".equals(key)) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8).trim();
                } catch (IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
