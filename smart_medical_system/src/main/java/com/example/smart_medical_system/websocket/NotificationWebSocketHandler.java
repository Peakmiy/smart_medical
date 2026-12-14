package com.example.smart_medical_system.websocket;

import com.example.smart_medical_system.config.AuthContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 医患全局实时状态通知 WebSocket 处理器（按 ROLE:userId 维护多端/多标签页在线连接）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationWebSocketHandler extends TextWebSocketHandler {

    private static final int SEND_TIME_LIMIT_MS = 5000;
    private static final int BUFFER_SIZE_LIMIT_BYTES = 64 * 1024;

    private final ObjectMapper objectMapper;
    private final Map<String, Map<String, WebSocketSession>> userSessions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String userKey = getUserKey(session);
        if (userKey == null) {
            return;
        }
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT_MS, BUFFER_SIZE_LIMIT_BYTES);
        Map<String, WebSocketSession> sessions = userSessions.compute(userKey, (k, existing) -> {
            Map<String, WebSocketSession> target = existing != null ? existing : new ConcurrentHashMap<>();
            target.put(session.getId(), safeSession);
            return target;
        });
        log.debug("Notification WS connected | userKey={} | sessionId={} | activeSessions={}",
                userKey, session.getId(), sessions.size());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload();
        if ("ping".equals(payload)) {
            String userKey = getUserKey(session);
            Map<String, WebSocketSession> sessions = userKey != null ? userSessions.get(userKey) : null;
            WebSocketSession safeSender = sessions != null ? sessions.get(session.getId()) : session;
            sendSafely(safeSender != null ? safeSender : session, new TextMessage("pong"));
        }
    }

    public void pushToUser(String role, Long userId, Map<String, Object> payload) {
        if (role == null || userId == null || payload == null) {
            return;
        }
        String userKey = AuthContext.buildLoginId(role, userId);
        Map<String, WebSocketSession> sessions = userSessions.get(userKey);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (IOException e) {
            log.error("Serialize notification payload failed | userKey={}", userKey, e);
            return;
        }
        TextMessage textMessage = new TextMessage(json);
        for (WebSocketSession s : sessions.values()) {
            sendSafely(s, textMessage);
        }
        log.info("Pushed realtime notification | userKey={} | event={} | sessions={}",
                userKey, payload.get("event"), sessions.size());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Notification WS transport error | sessionId={} | err={}", session.getId(), exception.getMessage());
        removeSession(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    private void removeSession(WebSocketSession session) {
        String userKey = getUserKey(session);
        if (userKey == null) {
            return;
        }
        userSessions.computeIfPresent(userKey, (k, sessions) -> {
            sessions.remove(session.getId());
            return sessions.isEmpty() ? null : sessions;
        });
    }

    private void sendSafely(WebSocketSession session, TextMessage message) {
        if (session == null || !session.isOpen()) return;
        try {
            session.sendMessage(message);
        } catch (Exception e) {
            log.debug("Notification WS send failed | sessionId={} | err={}", session.getId(), e.getMessage());
        }
    }

    private String getUserKey(WebSocketSession session) {
        Object attr = session.getAttributes().get("userKey");
        return attr != null ? String.valueOf(attr) : null;
    }
}
