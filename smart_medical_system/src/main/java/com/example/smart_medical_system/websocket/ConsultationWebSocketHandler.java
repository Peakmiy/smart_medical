package com.example.smart_medical_system.websocket;

import com.example.smart_medical_system.entity.ChatMessage;
import com.example.smart_medical_system.mapper.ChatMessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class ConsultationWebSocketHandler extends TextWebSocketHandler {
    private final ChatMessageMapper chatMessageMapper;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final Map<String, Map<String, WebSocketSession>> rooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String consultationId = getConsultationId(session);
        Long userId = (Long) session.getAttributes().get("userId");
        String role = (String) session.getAttributes().get("role");
        rooms.computeIfAbsent(consultationId, k -> new ConcurrentHashMap<>())
                .put(session.getId(), session);
        log.info("WebSocket connected | consultationId={} | sessionId={} | userId={} | role={} | roomSize={}",
                consultationId, session.getId(), userId, role,
                rooms.get(consultationId).size());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        String payload = message.getPayload();
        if ("ping".equals(payload)) {
            session.sendMessage(new TextMessage("pong"));
            return;
        }
        if ("pong".equals(payload)) {
            return;
        }
        String consultationId = getConsultationId(session);
        Long userId = (Long) session.getAttributes().get("userId");
        String role = (String) session.getAttributes().get("role");

        ChatMessage msg = new ChatMessage();
        msg.setConsultationId(Long.parseLong(consultationId));
        msg.setSenderType(role);
        msg.setSenderId(userId);
        msg.setContent(message.getPayload());
        msg.setSendTime(LocalDateTime.now());
        chatMessageMapper.insert(msg);

        // 广播完整的 JSON 消息给所有人（包括自己）
        Map<String, WebSocketSession> room = rooms.get(consultationId);
        if (room != null) {
            String json = objectMapper.writeValueAsString(msg);
            log.info("Broadcast ws message | consultationId={} | roomSize={} | msgId={} | sender={}",
                    consultationId, room.size(), msg.getId(), userId);
            TextMessage broadcast = new TextMessage(json);
            for (WebSocketSession s : room.values()) {
                if (s.isOpen()) {
                    s.sendMessage(broadcast);
                }
            }
        } else {
            log.warn("Broadcast ws message but no room | consultationId={}", consultationId);
        }
    }

    public void broadcastMessage(ChatMessage msg) {
        String consultationId = String.valueOf(msg.getConsultationId());
        Map<String, WebSocketSession> room = rooms.get(consultationId);
        if (room != null) {
            try {
                String json = objectMapper.writeValueAsString(msg);
                log.info("Broadcast ws message (service) | consultationId={} | roomSize={} | msgId={}",
                        consultationId, room.size(), msg.getId());
                TextMessage broadcast = new TextMessage(json);
                for (WebSocketSession s : room.values()) {
                    if (s.isOpen()) {
                        s.sendMessage(broadcast);
                    }
                }
            } catch (IOException e) {
                log.error("Broadcast ws message failed", e);
            }
        } else {
            log.warn("Broadcast ws message (service) but no room | consultationId={}", consultationId);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String consultationId = getConsultationId(session);
        Map<String, WebSocketSession> room = rooms.get(consultationId);
        if (room != null) {
            room.remove(session.getId());
            if (room.isEmpty()) rooms.remove(consultationId);
        }
        log.info("WebSocket closed | consultationId={} | sessionId={} | status={} | remaining={}",
                consultationId, session.getId(), status,
                room != null ? room.size() : 0);
    }

    private String getConsultationId(WebSocketSession session) {
        String path = session.getUri().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}