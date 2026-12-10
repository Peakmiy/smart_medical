package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.mapper.*;
import com.example.smart_medical_system.service.ConsultationService;
import com.example.smart_medical_system.websocket.ConsultationWebSocketHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConsultationServiceImpl implements ConsultationService {
    private final ConsultationMapper consultationMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final AppointmentMapper appointmentMapper;
    private final ConsultationWebSocketHandler wsHandler;

    @Override
    public Page<Consultation> listByPatient(Long patientId, int page, int size) {
        return consultationMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getPatientId, patientId)
                        .orderByDesc(Consultation::getCreateTime));
    }

    @Override
    public Page<Consultation> listByDoctor(Long doctorId, int page, int size) {
        return consultationMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getDoctorId, doctorId)
                        .orderByDesc(Consultation::getCreateTime));
    }

    @Override
    public Page<ChatMessage> getMessages(Long consultationId, int page, int size) {
        return chatMessageMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<ChatMessage>()
                        .eq(ChatMessage::getConsultationId, consultationId)
                        .orderByAsc(ChatMessage::getSendTime));
    }

    @Override
    @Transactional
    public ChatMessage sendMessage(Long consultationId, Long senderId, String senderType, String content) {
        ChatMessage msg = new ChatMessage();
        msg.setConsultationId(consultationId);
        msg.setSenderType(senderType);
        msg.setSenderId(senderId);
        msg.setContent(content);
        msg.setSendTime(LocalDateTime.now());
        chatMessageMapper.insert(msg);
        // 广播给所有连接的 WebSocket 客户端
        wsHandler.broadcastMessage(msg);
        return msg;
    }

    @Override
    public void finishConsultation(Long consultationId, Long doctorId) {
        Consultation c = consultationMapper.selectById(consultationId);
        if (c == null || !c.getDoctorId().equals(doctorId))
            throw new BusinessException(ErrorCode.CONSULTATION_NOT_FOUND);
        c.setStatus("COMPLETED");
        c.setEndTime(LocalDateTime.now());
        consultationMapper.updateById(c);
        Appointment appt = appointmentMapper.selectById(c.getAppointmentId());
        if (appt != null) {
            appt.setStatus("COMPLETED");
            appointmentMapper.updateById(appt);
        }
    }

    @Override
    public Consultation getById(Long id) {
        return consultationMapper.selectById(id);
    }

    @Override
    @Transactional
    public synchronized Consultation getOrCreateByAppointmentId(Long appointmentId) {
        Consultation existing = findByAppointmentId(appointmentId);
        if (existing != null) {
            return existing;
        }
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        Consultation c = new Consultation();
        c.setAppointmentId(appointmentId);
        c.setPatientId(appt.getPatientId());
        c.setDoctorId(appt.getDoctorId());
        c.setStatus("IN_PROGRESS");
        c.setStartTime(LocalDateTime.now());
        try {
            consultationMapper.insert(c);
        } catch (DuplicateKeyException e) {
            // 并发创建时，唯一索引保证只有一条成功；这里取已有记录
            log.info("Concurrent consultation creation for appointment {}, reuse existing", appointmentId);
            existing = findByAppointmentId(appointmentId);
            if (existing != null) {
                return existing;
            }
            throw new BusinessException(ErrorCode.CONSULTATION_CREATE_FAILED);
        }
        appt.setStatus("IN_PROGRESS");
        appointmentMapper.updateById(appt);
        return c;
    }

    private Consultation findByAppointmentId(Long appointmentId) {
        List<Consultation> list = consultationMapper.selectList(
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getAppointmentId, appointmentId)
                        .orderByDesc(Consultation::getCreateTime));
        return list.isEmpty() ? null : list.get(0);
    }
}
