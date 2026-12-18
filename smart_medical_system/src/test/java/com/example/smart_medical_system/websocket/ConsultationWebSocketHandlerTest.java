package com.example.smart_medical_system.websocket;

import com.example.smart_medical_system.config.UploadProperties;
import com.example.smart_medical_system.entity.ChatMessage;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.mapper.ChatMessageMapper;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ConsultationWebSocketHandlerTest {

    @Mock
    private ChatMessageMapper chatMessageMapper;
    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private WebSocketSession session;

    private ConsultationWebSocketHandler handler;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        UploadProperties uploadProperties = new UploadProperties();
        handler = new ConsultationWebSocketHandler(
                chatMessageMapper, consultationMapper, patientMapper, doctorMapper, objectMapper, uploadProperties);

        Map<String, Object> attrs = new HashMap<>();
        attrs.put("consultationId", 101L);
        attrs.put("userId", 3L);
        attrs.put("role", "PATIENT");
        lenient().when(session.getAttributes()).thenReturn(attrs);
        lenient().when(session.getId()).thenReturn("ws-test-session");
        lenient().when(session.isOpen()).thenReturn(true);
        handler.afterConnectionEstablished(session);
    }

    @AfterEach
    void tearDown() {
        handler.afterConnectionClosed(session, CloseStatus.NORMAL);
    }

    private Consultation activeConsultation() {
        Consultation c = new Consultation();
        c.setId(101L);
        c.setPatientId(3L);
        c.setDoctorId(7L);
        c.setStatus("IN_PROGRESS");
        return c;
    }

    @Test
    void handleTextMessage_acceptsJsonWithTextAndImageUrl() throws Exception {
        when(consultationMapper.selectById(101L)).thenReturn(activeConsultation());
        Patient p = new Patient();
        p.setId(3L);
        p.setName("张小明");
        when(patientMapper.selectById(3L)).thenReturn(p);

        String json = "{\"content\":\"医生帮忙看下报告\",\"imageUrl\":\"/uploads/consultations/202612/lab.png\"}";
        handler.handleTextMessage(session, new TextMessage(json));

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatMessageMapper).insert(captor.capture());
        ChatMessage saved = captor.getValue();
        assertEquals("医生帮忙看下报告", saved.getContent());
        assertEquals("/uploads/consultations/202612/lab.png", saved.getImageUrl());
        assertEquals("PATIENT", saved.getSenderType());
        assertEquals("张小明", saved.getSenderName());
        verify(session, atLeastOnce()).sendMessage(any(TextMessage.class));
    }

    @Test
    void handleTextMessage_acceptsJsonPureImage() {
        when(consultationMapper.selectById(101L)).thenReturn(activeConsultation());

        String json = "{\"imageUrl\":\"/uploads/consultations/202612/only.webp\"}";
        handler.handleTextMessage(session, new TextMessage(json));

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatMessageMapper).insert(captor.capture());
        ChatMessage saved = captor.getValue();
        assertNull(saved.getContent());
        assertEquals("/uploads/consultations/202612/only.webp", saved.getImageUrl());
    }

    @Test
    void handleTextMessage_remainsBackwardCompatibleWithPlainText() {
        when(consultationMapper.selectById(101L)).thenReturn(activeConsultation());

        handler.handleTextMessage(session, new TextMessage("您好，我有点发烧"));

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatMessageMapper).insert(captor.capture());
        ChatMessage saved = captor.getValue();
        assertEquals("您好，我有点发烧", saved.getContent());
        assertNull(saved.getImageUrl());
    }

    @Test
    void handleTextMessage_rejectsIllegalImageUrlAndNotifiesSender() throws Exception {
        when(consultationMapper.selectById(101L)).thenReturn(activeConsultation());

        String json = "{\"content\":\"看图\",\"imageUrl\":\"https://evil.example/a.png\"}";
        handler.handleTextMessage(session, new TextMessage(json));

        verify(chatMessageMapper, never()).insert(any(ChatMessage.class));
        ArgumentCaptor<TextMessage> msgCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(msgCaptor.capture());
        assertTrue(msgCaptor.getValue().getPayload().contains("MESSAGE_REJECTED"));
    }

    @Test
    void handleTextMessage_rejectsEmptyJsonObject() throws Exception {
        when(consultationMapper.selectById(101L)).thenReturn(activeConsultation());

        handler.handleTextMessage(session, new TextMessage("{}"));

        verify(chatMessageMapper, never()).insert(any(ChatMessage.class));
        ArgumentCaptor<TextMessage> msgCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session).sendMessage(msgCaptor.capture());
        assertTrue(msgCaptor.getValue().getPayload().contains("MESSAGE_REJECTED"));
    }
}
