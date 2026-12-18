package com.example.smart_medical_system.websocket;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ConsultationImageUrlValidator;
import com.example.smart_medical_system.config.UploadProperties;
import com.example.smart_medical_system.entity.ChatMessage;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.enums.ConsultationStatus;
import com.example.smart_medical_system.enums.SenderType;
import com.example.smart_medical_system.mapper.ChatMessageMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class ConsultationWebSocketHandler extends TextWebSocketHandler {
    private static final int SEND_TIME_LIMIT_MS = 5000;
    private static final int BUFFER_SIZE_LIMIT_BYTES = 64 * 1024;

    private final ChatMessageMapper chatMessageMapper;
    private final ConsultationMapper consultationMapper;
    private final PatientMapper patientMapper;
    private final DoctorMapper doctorMapper;
    private final ObjectMapper objectMapper;
    private final UploadProperties uploadProperties;
    private static final Map<String, Map<String, WebSocketSession>> rooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String consultationId = getConsultationId(session);
        Long userId = (Long) session.getAttributes().get("userId");
        String role = (String) session.getAttributes().get("role");
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT_MS, BUFFER_SIZE_LIMIT_BYTES);
        Map<String, WebSocketSession> room = rooms.compute(consultationId, (k, existing) -> {
            Map<String, WebSocketSession> target = existing != null ? existing : new ConcurrentHashMap<>();
            target.put(session.getId(), safeSession);
            return target;
        });
        log.info("WebSocket connected | consultationId={} | sessionId={} | userId={} | role={} | roomSize={}",
                consultationId, session.getId(), userId, role, room.size());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload();
        String consultationId = getConsultationId(session);
        Map<String, WebSocketSession> room = rooms.get(consultationId);
        WebSocketSession safeSender = room != null ? room.get(session.getId()) : session;
        if ("ping".equals(payload)) {
            sendSafely(safeSender != null ? safeSender : session, new TextMessage("pong"));
            return;
        }
        if ("pong".equals(payload) || payload == null || payload.isBlank()) {
            return;
        }

        Long cid = (Long) session.getAttributes().get("consultationId");
        if (cid == null) {
            try {
                cid = Long.parseLong(consultationId);
            } catch (NumberFormatException e) {
                return;
            }
        }
        Consultation consultation = consultationMapper.selectById(cid);
        if (consultation == null || !ConsultationStatus.IN_PROGRESS.matches(consultation.getStatus())) {
            log.warn("Reject ws message for non-active consultation | consultationId={}", cid);
            if (consultation != null && ConsultationStatus.COMPLETED.matches(consultation.getStatus())) {
                sendConsultationFinishedToSession(safeSender != null ? safeSender : session, cid, consultation.getEndTime());
            }
            return;
        }

        Long userId = (Long) session.getAttributes().get("userId");
        String role = (String) session.getAttributes().get("role");
        String senderType = SenderType.fromCode(role).map(SenderType::getCode).orElse(null);
        if (senderType == null) {
            log.warn("Reject ws message with invalid sender role | consultationId={} | role={}", cid, role);
            return;
        }

        ParsedWsPayload parsed = parseIncomingPayload(payload);
        String urlPrefix = uploadProperties != null ? uploadProperties.getNormalizedUrlPrefix() : null;
        String normalizedImageUrl;
        try {
            normalizedImageUrl = ConsultationImageUrlValidator.normalizeAndValidate(parsed.imageUrl(), urlPrefix);
        } catch (BusinessException ex) {
            log.warn("Reject ws message with invalid imageUrl | consultationId={} | err={}", cid, ex.getMessage());
            sendMessageRejectedToSession(safeSender != null ? safeSender : session, cid, ex.getMessage());
            return;
        }
        String normalizedContent = (parsed.content() == null || parsed.content().isBlank())
                ? null : parsed.content().trim();
        if (normalizedContent == null && normalizedImageUrl == null) {
            log.warn("Reject empty ws message | consultationId={}", cid);
            sendMessageRejectedToSession(safeSender != null ? safeSender : session, cid, "消息内容和图片不能同时为空");
            return;
        }

        ChatMessage msg = new ChatMessage();
        msg.setConsultationId(cid);
        msg.setSenderType(senderType);
        msg.setSenderId(userId);
        msg.setContent(normalizedContent);
        msg.setImageUrl(normalizedImageUrl);
        msg.setSendTime(LocalDateTime.now());
        chatMessageMapper.insert(msg);
        msg.setSenderName(resolveSenderName(senderType, userId));

        broadcastMessage(msg);
    }

    private ParsedWsPayload parseIncomingPayload(String rawPayload) {
        String trimmed = rawPayload.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                JsonNode node = objectMapper.readTree(trimmed);
                if (node != null && node.isObject()) {
                    String content = node.has("content") && !node.get("content").isNull()
                            ? node.get("content").asText(null) : null;
                    String imageUrl = node.has("imageUrl") && !node.get("imageUrl").isNull()
                            ? node.get("imageUrl").asText(null) : null;
                    return new ParsedWsPayload(content, imageUrl);
                }
            } catch (JsonProcessingException ignored) {
                // 非合法 JSON，按纯文本向下兼容
            }
        }
        return new ParsedWsPayload(trimmed, null);
    }

    private void sendMessageRejectedToSession(WebSocketSession session, Long consultationId, String reason) {
        Map<String, Object> payload = Map.of(
                "type", "SYSTEM",
                "event", "MESSAGE_REJECTED",
                "consultationId", consultationId,
                "message", reason != null ? reason : "消息格式不正确"
        );
        try {
            sendSafely(session, new TextMessage(objectMapper.writeValueAsString(payload)));
        } catch (IOException e) {
            log.error("Serialize ws rejected event failed | consultationId={}", consultationId, e);
        }
    }

    private record ParsedWsPayload(String content, String imageUrl) {}

    private String resolveSenderName(String senderType, Long userId) {
        if (userId == null) return null;
        if (SenderType.PATIENT.matches(senderType)) {
            Patient p = patientMapper.selectById(userId);
            return (p != null && p.getName() != null && !p.getName().isBlank()) ? p.getName().trim() : null;
        }
        if (SenderType.DOCTOR.matches(senderType)) {
            Doctor d = doctorMapper.selectById(userId);
            return (d != null && d.getName() != null && !d.getName().isBlank()) ? d.getName().trim() : null;
        }
        return null;
    }

    public void broadcastMessage(ChatMessage msg) {
        String consultationId = String.valueOf(msg.getConsultationId());
        Map<String, WebSocketSession> room = rooms.get(consultationId);
        if (room == null || room.isEmpty()) {
            log.debug("Broadcast ws message but no active room | consultationId={}", consultationId);
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(msg);
        } catch (IOException e) {
            log.error("Serialize ws message failed | msgId={}", msg.getId(), e);
            return;
        }
        log.info("Broadcast ws message | consultationId={} | roomSize={} | msgId={}",
                consultationId, room.size(), msg.getId());
        TextMessage broadcast = new TextMessage(json);
        for (WebSocketSession s : room.values()) {
            sendSafely(s, broadcast);
        }
    }

    public void broadcastConsultationFinished(Long consultationId, LocalDateTime endTime) {
        if (consultationId == null) {
            return;
        }
        String key = String.valueOf(consultationId);
        Map<String, WebSocketSession> room = rooms.remove(key);
        if (room == null || room.isEmpty()) {
            log.debug("Broadcast consultation finished but no active room | consultationId={}", consultationId);
            return;
        }
        TextMessage eventMessage = buildConsultationFinishedMessage(consultationId, endTime);
        if (eventMessage == null) {
            return;
        }
        log.info("Broadcast consultation finished | consultationId={} | roomSize={}", consultationId, room.size());
        CloseStatus finishedClose = new CloseStatus(CloseStatus.NORMAL.getCode(), "CONSULTATION_FINISHED");
        for (WebSocketSession s : room.values()) {
            sendSafely(s, eventMessage);
            closeSafely(s, finishedClose);
        }
    }

    private void sendConsultationFinishedToSession(WebSocketSession session, Long consultationId, LocalDateTime endTime) {
        TextMessage eventMessage = buildConsultationFinishedMessage(consultationId, endTime);
        if (eventMessage != null) {
            sendSafely(session, eventMessage);
        }
        closeSafely(session, new CloseStatus(CloseStatus.NORMAL.getCode(), "CONSULTATION_FINISHED"));
    }

    private TextMessage buildConsultationFinishedMessage(Long consultationId, LocalDateTime endTime) {
        Map<String, Object> payload = Map.of(
                "type", "SYSTEM",
                "event", "CONSULTATION_FINISHED",
                "consultationId", consultationId,
                "status", ConsultationStatus.COMPLETED.getCode(),
                "endTime", (endTime != null ? endTime : LocalDateTime.now()).toString(),
                "message", "医生已结束本次问诊，您可以前往查看电子病历与处方"
        );
        try {
            return new TextMessage(objectMapper.writeValueAsString(payload));
        } catch (IOException e) {
            log.error("Serialize consultation finished event failed | consultationId={}", consultationId, e);
            return null;
        }
    }

    private void closeSafely(WebSocketSession session, CloseStatus status) {
        if (session == null || !session.isOpen()) return;
        try {
            session.close(status);
        } catch (Exception e) {
            log.debug("WebSocket close ignored | sessionId={} | err={}", session.getId(), e.getMessage());
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("WebSocket transport error | sessionId={} | err={}", session.getId(), exception.getMessage());
        removeSession(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        int remaining = removeSession(session);
        log.info("WebSocket closed | consultationId={} | sessionId={} | status={} | remaining={}",
                getConsultationId(session), session.getId(), status, remaining);
    }

    private int removeSession(WebSocketSession session) {
        String consultationId = getConsultationId(session);
        final int[] remaining = {0};
        rooms.computeIfPresent(consultationId, (k, room) -> {
            room.remove(session.getId());
            remaining[0] = room.size();
            return room.isEmpty() ? null : room;
        });
        return remaining[0];
    }

    private void sendSafely(WebSocketSession session, TextMessage message) {
        if (session == null || !session.isOpen()) return;
        try {
            session.sendMessage(message);
        } catch (Exception e) {
            log.warn("WebSocket send failed | sessionId={} | err={}", session.getId(), e.getMessage());
        }
    }

    private String getConsultationId(WebSocketSession session) {
        Object attr = session.getAttributes().get("consultationId");
        if (attr != null) {
            return String.valueOf(attr);
        }
        String path = session.getUri() != null ? session.getUri().getPath() : "";
        return path.substring(path.lastIndexOf('/') + 1);
    }
}