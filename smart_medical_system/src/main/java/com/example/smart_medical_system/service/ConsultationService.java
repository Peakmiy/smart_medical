package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.entity.ChatMessage;
import com.example.smart_medical_system.entity.Consultation;

import java.time.LocalDate;

public interface ConsultationService {

    Page<Consultation> listByPatient(Long patientId, int page, int size);

    Page<Consultation> listByPatient(Long patientId, String status, String keyword, Long deptId,
                                     LocalDate startDate, LocalDate endDate, int page, int size);

    Page<Consultation> listByDoctor(Long doctorId, int page, int size);

    Page<Consultation> listByDoctor(Long doctorId, LocalDate appointmentDate, int page, int size);

    Page<ChatMessage> getMessages(Long consultationId, Long currentUserId, String currentRole, int page, int size);

    ChatMessage sendMessage(Long consultationId, Long senderId, String senderType, String content);

    ChatMessage sendMessage(Long consultationId, Long senderId, String senderType, String content, String imageUrl);

    void finishConsultation(Long consultationId, Long doctorId);

    Consultation getById(Long id);

    Consultation getOrCreateByAppointmentId(Long appointmentId, Long currentUserId, String currentRole);
}
