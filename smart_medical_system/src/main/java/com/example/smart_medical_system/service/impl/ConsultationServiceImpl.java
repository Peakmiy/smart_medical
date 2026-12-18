package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ConsultationImageUrlValidator;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.config.UploadProperties;
import com.example.smart_medical_system.entity.*;
import com.example.smart_medical_system.enums.AppointmentStatus;
import com.example.smart_medical_system.enums.ConsultationStatus;
import com.example.smart_medical_system.enums.SenderType;
import com.example.smart_medical_system.mapper.*;
import com.example.smart_medical_system.service.ConsultationService;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import com.example.smart_medical_system.websocket.ConsultationWebSocketHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConsultationServiceImpl implements ConsultationService {
    private final ConsultationMapper consultationMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final AppointmentMapper appointmentMapper;
    private final PatientMapper patientMapper;
    private final DoctorMapper doctorMapper;
    private final DepartmentCacheService departmentCacheService;
    private final MedicalRecordMapper medicalRecordMapper;
    private final PrescriptionMapper prescriptionMapper;
    private final PrescriptionOrderMapper prescriptionOrderMapper;
    private final ConsultationWebSocketHandler wsHandler;
    private final RealtimeNotificationService realtimeNotificationService;
    private final TransactionTemplate transactionTemplate;
    private final UploadProperties uploadProperties;

    @Override
    public Page<Consultation> listByPatient(Long patientId, int page, int size) {
        return listByPatient(patientId, null, null, null, null, null, page, size);
    }

    @Override
    public Page<Consultation> listByPatient(Long patientId, String status, String keyword, Long deptId,
                                            LocalDate startDate, LocalDate endDate, int page, int size) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }

        List<Long> deptDoctorIds = null;
        if (deptId != null) {
            List<Doctor> deptDoctors = doctorMapper.selectList(
                    new LambdaQueryWrapper<Doctor>()
                            .select(Doctor::getId)
                            .eq(Doctor::getDeptId, deptId));
            if (deptDoctors == null || deptDoctors.isEmpty()) {
                return new Page<>(page, size, 0);
            }
            deptDoctorIds = deptDoctors.stream()
                    .map(Doctor::getId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (deptDoctorIds.isEmpty()) {
                return new Page<>(page, size, 0);
            }
        }

        List<Long> dateAppointmentIds = null;
        if (startDate != null || endDate != null) {
            LambdaQueryWrapper<Appointment> apptQw = new LambdaQueryWrapper<Appointment>()
                    .select(Appointment::getId)
                    .eq(Appointment::getPatientId, patientId);
            if (startDate != null) {
                apptQw.ge(Appointment::getAppointmentDate, startDate);
            }
            if (endDate != null) {
                apptQw.le(Appointment::getAppointmentDate, endDate);
            }
            List<Appointment> matchedAppointments = appointmentMapper.selectList(apptQw);
            if (matchedAppointments == null || matchedAppointments.isEmpty()) {
                return new Page<>(page, size, 0);
            }
            dateAppointmentIds = matchedAppointments.stream()
                    .map(Appointment::getId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (dateAppointmentIds.isEmpty()) {
                return new Page<>(page, size, 0);
            }
        }

        String trimmedKeyword = keyword == null ? null : keyword.trim();
        boolean hasKeyword = trimmedKeyword != null && !trimmedKeyword.isEmpty();
        List<Long> keywordDoctorIds = List.of();
        List<Long> keywordAppointmentIds = List.of();
        if (hasKeyword) {
            LambdaQueryWrapper<Doctor> doctorQw = new LambdaQueryWrapper<Doctor>()
                    .select(Doctor::getId);
            if (deptId != null) {
                doctorQw.eq(Doctor::getDeptId, deptId);
            }
            String strippedName = trimmedKeyword.endsWith("医生")
                    ? trimmedKeyword.substring(0, trimmedKeyword.length() - 2).trim()
                    : "";
            if (!strippedName.isEmpty()) {
                doctorQw.and(w -> w.like(Doctor::getName, trimmedKeyword)
                        .or()
                        .like(Doctor::getName, strippedName));
            } else {
                doctorQw.like(Doctor::getName, trimmedKeyword);
            }
            List<Doctor> matchedDoctors = doctorMapper.selectList(doctorQw);
            if (matchedDoctors != null && !matchedDoctors.isEmpty()) {
                keywordDoctorIds = matchedDoctors.stream()
                        .map(Doctor::getId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.toList());
            }

            List<MedicalRecord> matchedRecords = medicalRecordMapper.selectList(
                    new LambdaQueryWrapper<MedicalRecord>()
                            .select(MedicalRecord::getAppointmentId)
                            .eq(MedicalRecord::getPatientId, patientId)
                            .and(w -> w.like(MedicalRecord::getDiagnosis, trimmedKeyword)
                                    .or()
                                    .like(MedicalRecord::getChiefComplaint, trimmedKeyword)));
            if (matchedRecords != null && !matchedRecords.isEmpty()) {
                keywordAppointmentIds = matchedRecords.stream()
                        .map(MedicalRecord::getAppointmentId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.toList());
            }

            if (keywordDoctorIds.isEmpty() && keywordAppointmentIds.isEmpty()) {
                return new Page<>(page, size, 0);
            }
        }

        LambdaQueryWrapper<Consultation> qw = new LambdaQueryWrapper<Consultation>()
                .eq(Consultation::getPatientId, patientId);
        applyStatusFilter(qw, status);
        if (deptDoctorIds != null) {
            qw.in(Consultation::getDoctorId, deptDoctorIds);
        }
        if (dateAppointmentIds != null) {
            qw.in(Consultation::getAppointmentId, dateAppointmentIds);
        }
        if (hasKeyword) {
            final List<Long> finalKwDoctorIds = keywordDoctorIds;
            final List<Long> finalKwApptIds = keywordAppointmentIds;
            qw.and(w -> {
                if (!finalKwDoctorIds.isEmpty()) {
                    w.in(Consultation::getDoctorId, finalKwDoctorIds);
                }
                if (!finalKwApptIds.isEmpty()) {
                    if (!finalKwDoctorIds.isEmpty()) {
                        w.or();
                    }
                    w.in(Consultation::getAppointmentId, finalKwApptIds);
                }
            });
        }
        qw.orderByDesc(Consultation::getCreateTime);

        Page<Consultation> result = consultationMapper.selectPage(new Page<>(page, size), qw);
        fillDoctorAndDeptInfo(result.getRecords());
        fillAppointmentInfo(result.getRecords());
        fillMedicalRecordAndPrescriptionInfo(result.getRecords());
        return result;
    }

    @Override
    public Page<Consultation> listByDoctor(Long doctorId, int page, int size) {
        return listByDoctor(doctorId, null, page, size);
    }

    @Override
    public Page<Consultation> listByDoctor(Long doctorId, LocalDate appointmentDate, int page, int size) {
        LambdaQueryWrapper<Consultation> qw = new LambdaQueryWrapper<Consultation>()
                .eq(Consultation::getDoctorId, doctorId);
        if (appointmentDate != null) {
            List<Appointment> matchedAppointments = appointmentMapper.selectList(
                    new LambdaQueryWrapper<Appointment>()
                            .select(Appointment::getId)
                            .eq(Appointment::getDoctorId, doctorId)
                            .eq(Appointment::getAppointmentDate, appointmentDate));
            if (matchedAppointments == null || matchedAppointments.isEmpty()) {
                return new Page<>(page, size, 0);
            }
            List<Long> matchedIds = matchedAppointments.stream()
                    .map(Appointment::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            if (matchedIds.isEmpty()) {
                return new Page<>(page, size, 0);
            }
            qw.in(Consultation::getAppointmentId, matchedIds);
        }
        qw.orderByDesc(Consultation::getCreateTime);
        Page<Consultation> result = consultationMapper.selectPage(new Page<>(page, size), qw);
        fillPatientInfo(result.getRecords());
        fillAppointmentInfo(result.getRecords());
        fillMedicalRecordAndPrescriptionInfo(result.getRecords());
        return result;
    }

    @Override
    public Page<ChatMessage> getMessages(Long consultationId, Long currentUserId, String currentRole, int page, int size) {
        verifyParticipant(consultationId, currentUserId, currentRole);
        Page<ChatMessage> result = chatMessageMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<ChatMessage>()
                        .eq(ChatMessage::getConsultationId, consultationId)
                        .orderByAsc(ChatMessage::getSendTime));
        fillSenderNames(result.getRecords());
        return result;
    }

    @Override
    @Transactional
    public ChatMessage sendMessage(Long consultationId, Long senderId, String senderType, String content) {
        return sendMessage(consultationId, senderId, senderType, content, null);
    }

    @Override
    @Transactional
    public ChatMessage sendMessage(Long consultationId, Long senderId, String senderType, String content, String imageUrl) {
        String normalizedContent = (content == null || content.isBlank()) ? null : content.trim();
        String urlPrefix = uploadProperties != null ? uploadProperties.getNormalizedUrlPrefix() : null;
        String normalizedImageUrl = ConsultationImageUrlValidator.normalizeAndValidate(imageUrl, urlPrefix);
        if (normalizedContent == null && normalizedImageUrl == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "消息内容和图片不能同时为空");
        }
        Consultation c = verifyParticipant(consultationId, senderId, senderType);
        if (!ConsultationStatus.IN_PROGRESS.matches(c.getStatus())) {
            throw new BusinessException(ErrorCode.CONSULTATION_FINISHED);
        }

        String normalizedSenderType = SenderType.fromCode(senderType)
                .map(SenderType::getCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "无效的消息发送者类型"));

        ChatMessage msg = new ChatMessage();
        msg.setConsultationId(consultationId);
        msg.setSenderType(normalizedSenderType);
        msg.setSenderId(senderId);
        msg.setContent(normalizedContent);
        msg.setImageUrl(normalizedImageUrl);
        msg.setSendTime(LocalDateTime.now());
        chatMessageMapper.insert(msg);
        msg.setSenderName(resolveSenderName(normalizedSenderType, senderId));

        // 事务提交后再广播 WebSocket，避免未提交或回滚产生幻读消息
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    wsHandler.broadcastMessage(msg);
                }
            });
        } else {
            wsHandler.broadcastMessage(msg);
        }
        return msg;
    }

    @Override
    @Transactional
    public void finishConsultation(Long consultationId, Long doctorId) {
        Consultation c = consultationMapper.selectById(consultationId);
        if (c == null || !c.getDoctorId().equals(doctorId)) {
            throw new BusinessException(ErrorCode.CONSULTATION_NOT_FOUND);
        }
        if (!ConsultationStatus.IN_PROGRESS.matches(c.getStatus())) {
            throw new BusinessException(ErrorCode.CONSULTATION_FINISHED);
        }
        verifyMedicalRecordExistsBeforeFinish(c.getAppointmentId());
        LocalDateTime now = LocalDateTime.now();
        int rows = consultationMapper.update(null, new LambdaUpdateWrapper<Consultation>()
                .eq(Consultation::getId, consultationId)
                .eq(Consultation::getDoctorId, doctorId)
                .eq(Consultation::getStatus, ConsultationStatus.IN_PROGRESS.getCode())
                .set(Consultation::getStatus, ConsultationStatus.COMPLETED.getCode())
                .set(Consultation::getEndTime, now)
                .set(Consultation::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONSULTATION_FINISHED);
        }
        if (c.getAppointmentId() != null) {
            appointmentMapper.update(null, new LambdaUpdateWrapper<Appointment>()
                    .eq(Appointment::getId, c.getAppointmentId())
                    .eq(Appointment::getStatus, AppointmentStatus.IN_PROGRESS.getCode())
                    .set(Appointment::getStatus, AppointmentStatus.COMPLETED.getCode())
                    .set(Appointment::getUpdateTime, now));
        }

        // 事务提交后再推送问诊结束事件，确保前端收到通知后查到的状态已是 COMPLETED
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    wsHandler.broadcastConsultationFinished(consultationId, now);
                }
            });
        } else {
            wsHandler.broadcastConsultationFinished(consultationId, now);
        }
        realtimeNotificationService.notifyPatientAppointmentCompleted(c.getPatientId(), c.getAppointmentId(), consultationId);
    }

    @Override
    public Consultation getById(Long id) {
        Consultation c = consultationMapper.selectById(id);
        fillPatientName(c);
        return c;
    }

    @Override
    public Consultation getOrCreateByAppointmentId(Long appointmentId, Long currentUserId, String currentRole) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null) {
            throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND);
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(currentRole) && appt.getPatientId().equals(currentUserId))
                || (AuthContext.ROLE_DOCTOR.equals(currentRole) && appt.getDoctorId().equals(currentUserId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限访问该预约的问诊会话");
        }

        Consultation existing = findByAppointmentId(appointmentId);
        if (existing != null) {
            fillPatientName(existing);
            return existing;
        }

        if (AppointmentStatus.UNPAID.matches(appt.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约尚未支付，请先完成支付");
        }
        if (AppointmentStatus.PAID.matches(appt.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "医生尚未确认接诊，请等待医生确认接诊后再进入问诊");
        }
        if (!AppointmentStatus.IN_PROGRESS.matches(appt.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前预约状态不可发起问诊");
        }

        try {
            Consultation created = transactionTemplate.execute(status -> {
                Consultation c = new Consultation();
                c.setAppointmentId(appointmentId);
                c.setPatientId(appt.getPatientId());
                c.setDoctorId(appt.getDoctorId());
                c.setStatus(ConsultationStatus.IN_PROGRESS.getCode());
                c.setStartTime(LocalDateTime.now());
                consultationMapper.insert(c);
                return c;
            });
            fillPatientName(created);
            return created;
        } catch (DuplicateKeyException e) {
            // 并发创建时，唯一索引保证只有一条成功；在独立新读中查回已提交记录
            log.info("Concurrent consultation creation for appointment {}, reuse existing", appointmentId);
            existing = findByAppointmentId(appointmentId);
            if (existing != null) {
                fillPatientName(existing);
                return existing;
            }
            throw new BusinessException(ErrorCode.CONSULTATION_CREATE_FAILED);
        }
    }

    private void verifyMedicalRecordExistsBeforeFinish(Long appointmentId) {
        if (appointmentId == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_REQUIRED);
        }
        List<MedicalRecord> records = medicalRecordMapper.selectList(
                new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getAppointmentId, appointmentId)
                        .orderByDesc(MedicalRecord::getCreateTime));
        if (records == null || records.isEmpty()) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_REQUIRED);
        }
        MedicalRecord latest = records.get(0);
        boolean hasChiefComplaint = latest.getChiefComplaint() != null && !latest.getChiefComplaint().isBlank();
        boolean hasDiagnosis = latest.getDiagnosis() != null && !latest.getDiagnosis().isBlank();
        if (!hasChiefComplaint && !hasDiagnosis) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_REQUIRED, "请至少填写主诉或临床诊断并保存电子病历后再完成问诊");
        }
    }

    private Consultation verifyParticipant(Long consultationId, Long userId, String role) {
        Consultation c = consultationMapper.selectById(consultationId);
        if (c == null) {
            throw new BusinessException(ErrorCode.CONSULTATION_NOT_FOUND);
        }
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(role) && c.getPatientId().equals(userId))
                || (AuthContext.ROLE_DOCTOR.equals(role) && c.getDoctorId().equals(userId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限访问该问诊会话");
        }
        return c;
    }

    private Consultation findByAppointmentId(Long appointmentId) {
        List<Consultation> list = consultationMapper.selectList(
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getAppointmentId, appointmentId)
                        .orderByDesc(Consultation::getCreateTime));
        return list.isEmpty() ? null : list.get(0);
    }

    private void fillPatientName(Consultation c) {
        if (c == null) return;
        if (c.getPatientId() != null) {
            Patient patient = patientMapper.selectById(c.getPatientId());
            c.setPatientName(resolvePatientDisplayName(patient, c.getPatientId()));
            if (patient != null) {
                c.setPatientGender(patient.getGender());
                c.setPatientAge(patient.getAge());
                c.setPatientAvatar(patient.getAvatar());
            }
        }
        if (c.getDoctorId() != null) {
            Doctor doctor = doctorMapper.selectById(c.getDoctorId());
            if (doctor != null) {
                c.setDoctorAvatar(doctor.getAvatar());
            }
        }
    }

    private void fillPatientInfo(List<Consultation> list) {
        if (list == null || list.isEmpty()) return;
        Set<Long> patientIds = list.stream()
                .map(Consultation::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Patient> patientMap = new HashMap<>();
        if (!patientIds.isEmpty()) {
            List<Patient> patients = patientMapper.selectBatchIds(patientIds);
            if (patients != null) {
                for (Patient p : patients) {
                    if (p != null && p.getId() != null) {
                        patientMap.put(p.getId(), p);
                    }
                }
            }
        }
        Set<Long> doctorIds = list.stream()
                .map(Consultation::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Doctor> doctorMap = new HashMap<>();
        if (!doctorIds.isEmpty()) {
            List<Doctor> doctors = doctorMapper.selectBatchIds(doctorIds);
            if (doctors != null) {
                for (Doctor d : doctors) {
                    if (d != null && d.getId() != null) {
                        doctorMap.put(d.getId(), d);
                    }
                }
            }
        }
        for (Consultation c : list) {
            Long pid = c.getPatientId();
            Patient p = pid == null ? null : patientMap.get(pid);
            c.setPatientName(resolvePatientDisplayName(p, pid));
            if (p != null) {
                c.setPatientGender(p.getGender());
                c.setPatientAge(p.getAge());
                c.setPatientAvatar(p.getAvatar());
            }
            Doctor d = c.getDoctorId() == null ? null : doctorMap.get(c.getDoctorId());
            if (d != null) {
                c.setDoctorAvatar(d.getAvatar());
            }
        }
    }

    private void fillDoctorAndDeptInfo(List<Consultation> list) {
        if (list == null || list.isEmpty()) return;
        Set<Long> doctorIds = list.stream()
                .map(Consultation::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (doctorIds.isEmpty()) return;

        List<Doctor> doctors = doctorMapper.selectBatchIds(doctorIds);
        Map<Long, Doctor> doctorMap = new HashMap<>();
        if (doctors != null) {
            for (Doctor d : doctors) {
                if (d != null && d.getId() != null) {
                    doctorMap.put(d.getId(), d);
                }
            }
        }
        Map<Long, String> deptNameMap = loadDepartmentNameMap();
        for (Consultation c : list) {
            Doctor d = c.getDoctorId() == null ? null : doctorMap.get(c.getDoctorId());
            if (d != null) {
                c.setDoctorName(d.getName());
                c.setDoctorTitle(d.getTitle());
                c.setDoctorAvatar(d.getAvatar());
                c.setDepartmentName(d.getDeptId() == null ? null : deptNameMap.get(d.getDeptId()));
            }
        }
    }

    private Map<Long, String> loadDepartmentNameMap() {
        if (departmentCacheService == null) {
            return Map.of();
        }
        List<Department> all = departmentCacheService.getAllDepartments();
        if (all == null || all.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> map = new HashMap<>(all.size());
        for (Department d : all) {
            if (d != null && d.getId() != null) {
                map.put(d.getId(), d.getName());
            }
        }
        return map;
    }

    private void fillMedicalRecordAndPrescriptionInfo(List<Consultation> list) {
        if (list == null || list.isEmpty()) return;
        Set<Long> appointmentIds = list.stream()
                .map(Consultation::getAppointmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, MedicalRecord> recordMap = new HashMap<>();
        if (!appointmentIds.isEmpty()) {
            List<MedicalRecord> records = medicalRecordMapper.selectList(
                    new LambdaQueryWrapper<MedicalRecord>()
                            .in(MedicalRecord::getAppointmentId, appointmentIds)
                            .orderByDesc(MedicalRecord::getCreateTime));
            if (records != null) {
                for (MedicalRecord r : records) {
                    if (r != null && r.getAppointmentId() != null) {
                        recordMap.putIfAbsent(r.getAppointmentId(), r);
                    }
                }
            }
        }

        Set<Long> recordIds = recordMap.values().stream()
                .map(MedicalRecord::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Integer> prescriptionCountMap = new HashMap<>();
        if (!recordIds.isEmpty()) {
            List<Prescription> prescriptions = prescriptionMapper.selectList(
                    new LambdaQueryWrapper<Prescription>()
                            .select(Prescription::getId, Prescription::getRecordId)
                            .in(Prescription::getRecordId, recordIds));
            if (prescriptions != null) {
                for (Prescription p : prescriptions) {
                    if (p != null && p.getRecordId() != null) {
                        prescriptionCountMap.merge(p.getRecordId(), 1, Integer::sum);
                    }
                }
            }
        }

        Map<Long, PrescriptionOrder> orderMap = new HashMap<>();
        if (!recordIds.isEmpty() && prescriptionOrderMapper != null) {
            List<PrescriptionOrder> orders = prescriptionOrderMapper.selectList(
                    new LambdaQueryWrapper<PrescriptionOrder>()
                            .in(PrescriptionOrder::getRecordId, recordIds));
            if (orders != null) {
                for (PrescriptionOrder po : orders) {
                    if (po != null && po.getRecordId() != null) {
                        orderMap.put(po.getRecordId(), po);
                    }
                }
            }
        }

        for (Consultation c : list) {
            MedicalRecord mr = c.getAppointmentId() == null ? null : recordMap.get(c.getAppointmentId());
            if (mr != null) {
                c.setHasMedicalRecord(true);
                c.setChiefComplaint(mr.getChiefComplaint());
                c.setDiagnosis(mr.getDiagnosis());
                int rxCount = mr.getId() == null ? 0 : prescriptionCountMap.getOrDefault(mr.getId(), 0);
                c.setPrescriptionCount(rxCount);
                PrescriptionOrder po = mr.getId() == null ? null : orderMap.get(mr.getId());
                if (po != null) {
                    c.setPrescriptionOrderStatus(po.getStatus());
                    c.setPrescriptionTotalAmount(po.getTotalAmount());
                    c.setPrescriptionPickupCode(po.getPickupCode());
                } else if (rxCount > 0) {
                    c.setPrescriptionOrderStatus("UNPAID");
                }
            } else {
                c.setHasMedicalRecord(false);
                c.setPrescriptionCount(0);
            }
        }
    }

    private void applyStatusFilter(LambdaQueryWrapper<Consultation> qw, String status) {
        if (status == null || status.isBlank()) return;
        List<String> statuses = java.util.Arrays.stream(status.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        if (statuses.size() == 1) {
            qw.eq(Consultation::getStatus, statuses.get(0));
        } else if (statuses.size() > 1) {
            qw.in(Consultation::getStatus, statuses);
        }
    }

    private void fillAppointmentInfo(List<Consultation> list) {
        if (list == null || list.isEmpty()) return;
        Set<Long> appointmentIds = list.stream()
                .map(Consultation::getAppointmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (appointmentIds.isEmpty()) return;
        List<Appointment> appointments = appointmentMapper.selectBatchIds(appointmentIds);
        if (appointments == null || appointments.isEmpty()) return;
        Map<Long, Appointment> apptMap = new HashMap<>();
        for (Appointment a : appointments) {
            if (a != null && a.getId() != null) {
                apptMap.put(a.getId(), a);
            }
        }
        for (Consultation c : list) {
            if (c.getAppointmentId() == null) continue;
            Appointment a = apptMap.get(c.getAppointmentId());
            if (a != null) {
                c.setAppointmentDate(a.getAppointmentDate());
                c.setAppointmentPeriod(a.getPeriod());
            }
        }
    }

    private String resolvePatientDisplayName(Patient p, Long patientId) {
        if (p != null && p.getName() != null && !p.getName().isBlank()) {
            return p.getName().trim();
        }
        if (p != null && p.getPhone() != null && !p.getPhone().isBlank()) {
            String trimmed = p.getPhone().trim();
            if (trimmed.length() >= 7) {
                return "用户" + trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
            }
            return "用户" + trimmed;
        }
        return patientId != null ? "患者 #" + patientId : null;
    }

    private void fillSenderNames(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) return;
        Set<Long> patientIds = messages.stream()
                .filter(m -> SenderType.PATIENT.matches(m.getSenderType()) && m.getSenderId() != null)
                .map(ChatMessage::getSenderId)
                .collect(Collectors.toSet());
        Set<Long> doctorIds = messages.stream()
                .filter(m -> SenderType.DOCTOR.matches(m.getSenderType()) && m.getSenderId() != null)
                .map(ChatMessage::getSenderId)
                .collect(Collectors.toSet());

        Map<Long, String> patientNames = new HashMap<>();
        if (!patientIds.isEmpty()) {
            for (Patient p : patientMapper.selectBatchIds(patientIds)) {
                if (p.getName() != null && !p.getName().isBlank()) {
                    patientNames.put(p.getId(), p.getName().trim());
                }
            }
        }
        Map<Long, String> doctorNames = new HashMap<>();
        if (!doctorIds.isEmpty()) {
            for (Doctor d : doctorMapper.selectBatchIds(doctorIds)) {
                if (d.getName() != null && !d.getName().isBlank()) {
                    doctorNames.put(d.getId(), d.getName().trim());
                }
            }
        }
        for (ChatMessage m : messages) {
            if (SenderType.PATIENT.matches(m.getSenderType()) && m.getSenderId() != null) {
                m.setSenderName(patientNames.get(m.getSenderId()));
            } else if (SenderType.DOCTOR.matches(m.getSenderType()) && m.getSenderId() != null) {
                m.setSenderName(doctorNames.get(m.getSenderId()));
            }
        }
    }

    private String resolveSenderName(String senderType, Long senderId) {
        if (senderId == null) return null;
        if (SenderType.PATIENT.matches(senderType)) {
            Patient p = patientMapper.selectById(senderId);
            return (p != null && p.getName() != null && !p.getName().isBlank()) ? p.getName().trim() : null;
        }
        if (SenderType.DOCTOR.matches(senderType)) {
            Doctor d = doctorMapper.selectById(senderId);
            return (d != null && d.getName() != null && !d.getName().isBlank()) ? d.getName().trim() : null;
        }
        return null;
    }
}
