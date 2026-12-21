package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.AuthContext;
import com.example.smart_medical_system.config.RedisContents;
import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.Department;
import com.example.smart_medical_system.entity.Doctor;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Patient;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import com.example.smart_medical_system.enums.ConsultationStatus;
import com.example.smart_medical_system.enums.PayMethod;
import com.example.smart_medical_system.enums.PrescriptionOrderStatus;
import com.example.smart_medical_system.enums.RefundStatus;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.mapper.PrescriptionOrderMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.PrescriptionService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PrescriptionServiceImpl implements PrescriptionService {

    private static final DateTimeFormatter TRADE_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter PICKUP_DATE_FMT = DateTimeFormatter.ofPattern("yyMMdd");
    private static final Duration PICKUP_SEQ_TTL = Duration.ofDays(2);

    private final PrescriptionMapper prescriptionMapper;
    private final PrescriptionOrderMapper prescriptionOrderMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicineMapper medicineMapper;
    private final ConsultationMapper consultationMapper;
    private final PatientMapper patientMapper;
    private final DoctorMapper doctorMapper;
    private final DepartmentCacheService departmentCacheService;
    private final RealtimeNotificationService realtimeNotificationService;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    @Transactional
    public Prescription create(Long doctorId, PrescriptionRequest req) {
        if (req == null || req.getRecordId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先保存电子病历后再开具处方");
        }
        MedicalRecord mr = requireDoctorOwnedRecord(req.getRecordId(), doctorId);
        ensureRecordAndOrderMutable(mr);

        if (req.getMedicineId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择药品");
        }
        Medicine medicine = medicineMapper.selectById(req.getMedicineId());
        if (medicine == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "所选药品不存在");
        }
        if (Integer.valueOf(0).equals(medicine.getStatus())) {
            throw new BusinessException(ErrorCode.MEDICINE_OFF_SHELF);
        }
        int days = validateDays(req.getDays());
        int quantity = validateQuantity(req.getQuantity());
        validateStockForRecord(mr.getId(), medicine, quantity, null);

        BigDecimal unitPrice = normalizeMoney(medicine.getReferencePrice());
        BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);

        Prescription p = new Prescription();
        p.setRecordId(mr.getId());
        p.setMedicineId(medicine.getId());
        // 以药品库为准填充名称、规格与单价快照，避免前端漏传或篡改
        p.setMedicineName(medicine.getName());
        p.setSpecification(medicine.getSpecification());
        p.setDosage(trimToNull(req.getDosage()));
        p.setUsageMethod(trimToNull(req.getUsageMethod()));
        p.setDays(days);
        p.setQuantity(quantity);
        p.setUnitPrice(unitPrice);
        p.setSubtotal(subtotal);
        p.setNotes(trimToNull(req.getNotes()));
        prescriptionMapper.insert(p);

        syncOrderForRecord(mr);
        return p;
    }

    @Override
    @Transactional
    public Prescription update(Long id, Long doctorId, PrescriptionRequest req) {
        Prescription existing = prescriptionMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_NOT_FOUND);
        }
        MedicalRecord mr = requireDoctorOwnedRecord(existing.getRecordId(), doctorId);
        ensureRecordAndOrderMutable(mr);

        if (req == null || req.getMedicineId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择药品");
        }
        Medicine medicine = medicineMapper.selectById(req.getMedicineId());
        if (medicine == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "所选药品不存在");
        }
        boolean medicineChanged = !Objects.equals(existing.getMedicineId(), medicine.getId());
        if (medicineChanged && Integer.valueOf(0).equals(medicine.getStatus())) {
            throw new BusinessException(ErrorCode.MEDICINE_OFF_SHELF);
        }
        int days = validateDays(req.getDays());
        int quantity = validateQuantity(req.getQuantity());
        validateStockForRecord(mr.getId(), medicine, quantity, existing.getId());

        BigDecimal unitPrice = normalizeMoney(medicine.getReferencePrice());
        BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);

        existing.setMedicineId(medicine.getId());
        existing.setMedicineName(medicine.getName());
        existing.setSpecification(medicine.getSpecification());
        existing.setDosage(trimToNull(req.getDosage()));
        existing.setUsageMethod(trimToNull(req.getUsageMethod()));
        existing.setDays(days);
        existing.setQuantity(quantity);
        existing.setUnitPrice(unitPrice);
        existing.setSubtotal(subtotal);
        existing.setNotes(trimToNull(req.getNotes()));
        prescriptionMapper.updateById(existing);

        syncOrderForRecord(mr);
        return existing;
    }

    @Override
    @Transactional
    public void delete(Long id, Long doctorId) {
        Prescription existing = prescriptionMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_NOT_FOUND);
        }
        MedicalRecord mr = requireDoctorOwnedRecord(existing.getRecordId(), doctorId);
        ensureRecordAndOrderMutable(mr);

        prescriptionMapper.deleteById(id);
        syncOrderForRecord(mr);
    }

    @Override
    public List<Prescription> getByRecordId(Long recordId, Long currentUserId, String currentRole) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        verifyRecordReadable(mr, currentUserId, currentRole);
        return listItemsByRecordId(recordId);
    }

    @Override
    public PrescriptionOrder getOrderByRecordId(Long recordId, Long currentUserId, String currentRole) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        verifyRecordReadable(mr, currentUserId, currentRole);

        List<Prescription> items = listItemsByRecordId(recordId);
        PrescriptionOrder order = findOrderByRecordId(recordId);
        if (order == null) {
            if (items.isEmpty()) {
                return null;
            }
            // 兼容历史未建单数据，构造待缴费视图
            order = buildTransientUnpaidOrder(mr, items);
        }
        enrichSingleOrder(order, mr, items);
        return order;
    }

    @Override
    @Transactional
    public PrescriptionOrder payOrder(Long recordId, Long patientId, String payMethod) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        if (!Objects.equals(mr.getPatientId(), patientId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限支付他人的处方单");
        }
        Consultation consultation = findConsultationByAppointmentId(mr.getAppointmentId());
        if (consultation == null || !ConsultationStatus.COMPLETED.matches(consultation.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "问诊尚未完成，请等待医生完成问诊后再缴费");
        }

        List<Prescription> items = listItemsByRecordId(recordId);
        if (items.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前病历尚未开具处方药品，无需缴费");
        }

        PrescriptionOrder order = findOrderByRecordId(recordId);
        if (order == null) {
            order = syncOrderForRecord(mr);
        }
        if (order == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_ORDER_NOT_FOUND);
        }
        if (PrescriptionOrderStatus.PAID.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该处方单已缴费，请凭取药码前往药房领药");
        }
        if (PrescriptionOrderStatus.DISPENSED.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该处方单已完成发药");
        }

        BigDecimal totalAmount = calculateTotalAmount(items);
        PayMethod resolvedMethod = resolvePayMethod(totalAmount, payMethod);

        // 按药品 ID 升序聚合扣减库存，避免并发死锁，同时防止超卖
        TreeMap<Long, Integer> qtyByMedicine = aggregateQuantitiesByMedicine(items);
        Map<Long, String> nameByMedicine = new HashMap<>();
        for (Prescription item : items) {
            if (item.getMedicineId() != null) {
                nameByMedicine.putIfAbsent(item.getMedicineId(), item.getMedicineName());
            }
        }
        for (Map.Entry<Long, Integer> entry : qtyByMedicine.entrySet()) {
            Long medId = entry.getKey();
            int qty = entry.getValue();
            int updated = medicineMapper.deductStock(medId, qty);
            if (updated == 0) {
                String medName = nameByMedicine.getOrDefault(medId, "药品 #" + medId);
                throw new BusinessException(ErrorCode.MEDICINE_OUT_OF_STOCK,
                        "药品「" + medName + "」库存不足，请联系医生调整处方或等待药房补货");
            }
        }

        LocalDateTime now = LocalDateTime.now();
        String tradeNo = generateTradeNo(order.getId(), now);
        String pickupCode = null;
        int rows = 0;
        for (int attempt = 0; attempt < 3; attempt++) {
            pickupCode = generateUniquePickupCode(now);
            try {
                rows = prescriptionOrderMapper.update(null, new LambdaUpdateWrapper<PrescriptionOrder>()
                        .eq(PrescriptionOrder::getId, order.getId())
                        .eq(PrescriptionOrder::getStatus, PrescriptionOrderStatus.UNPAID.getCode())
                        .set(PrescriptionOrder::getTotalAmount, totalAmount)
                        .set(PrescriptionOrder::getStatus, PrescriptionOrderStatus.PAID.getCode())
                        .set(PrescriptionOrder::getPayMethod, resolvedMethod.getCode())
                        .set(PrescriptionOrder::getPayTradeNo, tradeNo)
                        .set(PrescriptionOrder::getPayTime, now)
                        .set(PrescriptionOrder::getRefundStatus, RefundStatus.NONE.getCode())
                        .set(PrescriptionOrder::getRefundTime, null)
                        .set(PrescriptionOrder::getPickupCode, pickupCode)
                        .set(PrescriptionOrder::getUpdateTime, now));
                break;
            } catch (DuplicateKeyException ex) {
                log.warn("Pickup code collision on update, retrying | orderId={} | pickupCode={} | attempt={}",
                        order.getId(), pickupCode, attempt + 1);
                if (attempt == 2) {
                    throw new BusinessException(ErrorCode.CONFLICT, "取药码生成繁忙，请重试");
                }
            }
        }
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "处方单状态已变更，请刷新后重试");
        }

        PrescriptionOrder refreshed = prescriptionOrderMapper.selectById(order.getId());
        if (refreshed == null) {
            order.setTotalAmount(totalAmount);
            order.setStatus(PrescriptionOrderStatus.PAID.getCode());
            order.setPayMethod(resolvedMethod.getCode());
            order.setPayTradeNo(tradeNo);
            order.setPayTime(now);
            order.setRefundStatus(RefundStatus.NONE.getCode());
            order.setRefundTime(null);
            order.setPickupCode(pickupCode);
            refreshed = order;
        }
        enrichSingleOrder(refreshed, mr, items);
        return refreshed;
    }

    @Override
    @Transactional
    public PrescriptionOrder refundOrder(Long recordId, Long patientId) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        if (!Objects.equals(mr.getPatientId(), patientId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限操作他人的处方单");
        }

        PrescriptionOrder order = findOrderByRecordId(recordId);
        if (order == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_ORDER_NOT_FOUND);
        }
        if (PrescriptionOrderStatus.DISPENSED.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该处方已完成发药，无法申请退费");
        }
        if (!PrescriptionOrderStatus.PAID.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前处方尚未缴费，无需退费");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = prescriptionOrderMapper.update(null, new LambdaUpdateWrapper<PrescriptionOrder>()
                .eq(PrescriptionOrder::getId, order.getId())
                .eq(PrescriptionOrder::getStatus, PrescriptionOrderStatus.PAID.getCode())
                .set(PrescriptionOrder::getStatus, PrescriptionOrderStatus.UNPAID.getCode())
                .set(PrescriptionOrder::getRefundStatus, RefundStatus.REFUNDED.getCode())
                .set(PrescriptionOrder::getRefundTime, now)
                .set(PrescriptionOrder::getPickupCode, null)
                .set(PrescriptionOrder::getPayMethod, null)
                .set(PrescriptionOrder::getPayTradeNo, null)
                .set(PrescriptionOrder::getPayTime, null)
                .set(PrescriptionOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "处方单状态已变更，无法退费");
        }

        List<Prescription> items = listItemsByRecordId(recordId);
        TreeMap<Long, Integer> qtyByMedicine = aggregateQuantitiesByMedicine(items);
        for (Map.Entry<Long, Integer> entry : qtyByMedicine.entrySet()) {
            medicineMapper.restoreStock(entry.getKey(), entry.getValue());
        }

        PrescriptionOrder refreshed = prescriptionOrderMapper.selectById(order.getId());
        if (refreshed == null) {
            order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());
            order.setRefundStatus(RefundStatus.REFUNDED.getCode());
            order.setRefundTime(now);
            order.setPickupCode(null);
            order.setPayMethod(null);
            order.setPayTradeNo(null);
            order.setPayTime(null);
            refreshed = order;
        }
        enrichSingleOrder(refreshed, mr, items);
        return refreshed;
    }

    @Override
    public Page<PrescriptionOrder> listOrdersForAdmin(String status, String keyword, int page, int size) {
        LambdaQueryWrapper<PrescriptionOrder> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            String normalizedStatus = PrescriptionOrderStatus.fromCode(status)
                    .map(PrescriptionOrderStatus::getCode)
                    .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "无效的处方单状态筛选条件"));
            qw.eq(PrescriptionOrder::getStatus, normalizedStatus);
        }

        String trimmedKeyword = keyword == null ? null : keyword.trim();
        if (trimmedKeyword != null && !trimmedKeyword.isEmpty()) {
            List<Patient> matchedPatients = patientMapper.selectList(
                    new LambdaQueryWrapper<Patient>()
                            .select(Patient::getId)
                            .and(w -> w.like(Patient::getName, trimmedKeyword)
                                    .or()
                                    .like(Patient::getPhone, trimmedKeyword)));
            List<Long> matchedPatientIds = matchedPatients == null ? List.of() : matchedPatients.stream()
                    .map(Patient::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            List<Doctor> matchedDoctors = doctorMapper.selectList(
                    new LambdaQueryWrapper<Doctor>()
                            .select(Doctor::getId)
                            .like(Doctor::getName, trimmedKeyword));
            List<Long> matchedDoctorIds = matchedDoctors == null ? List.of() : matchedDoctors.stream()
                    .map(Doctor::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            qw.and(w -> {
                w.like(PrescriptionOrder::getPickupCode, trimmedKeyword);
                if (!matchedPatientIds.isEmpty()) {
                    w.or().in(PrescriptionOrder::getPatientId, matchedPatientIds);
                }
                if (!matchedDoctorIds.isEmpty()) {
                    w.or().in(PrescriptionOrder::getDoctorId, matchedDoctorIds);
                }
            });
        }

        qw.orderByDesc(PrescriptionOrder::getUpdateTime).orderByDesc(PrescriptionOrder::getId);
        Page<PrescriptionOrder> result = prescriptionOrderMapper.selectPage(new Page<>(page, size), qw);
        enrichOrdersForAdmin(result.getRecords());
        return result;
    }

    @Override
    public PrescriptionOrder getOrderDetailForAdmin(Long orderId) {
        PrescriptionOrder order = prescriptionOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_ORDER_NOT_FOUND);
        }
        enrichOrdersForAdmin(List.of(order));
        return order;
    }

    @Override
    @Transactional
    public PrescriptionOrder dispenseOrder(Long orderId, Long adminId) {
        PrescriptionOrder order = prescriptionOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_ORDER_NOT_FOUND);
        }
        if (PrescriptionOrderStatus.DISPENSED.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该处方已完成发药，请勿重复核销");
        }
        if (!PrescriptionOrderStatus.PAID.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅已缴费待取药的处方单可执行发药核销");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = prescriptionOrderMapper.update(null, new LambdaUpdateWrapper<PrescriptionOrder>()
                .eq(PrescriptionOrder::getId, orderId)
                .eq(PrescriptionOrder::getStatus, PrescriptionOrderStatus.PAID.getCode())
                .set(PrescriptionOrder::getStatus, PrescriptionOrderStatus.DISPENSED.getCode())
                .set(PrescriptionOrder::getDispenseTime, now)
                .set(PrescriptionOrder::getDispensedBy, adminId)
                .set(PrescriptionOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "处方单状态已变更，请刷新后重试");
        }

        PrescriptionOrder refreshed = prescriptionOrderMapper.selectById(orderId);
        if (refreshed == null) {
            order.setStatus(PrescriptionOrderStatus.DISPENSED.getCode());
            order.setDispenseTime(now);
            order.setDispensedBy(adminId);
            refreshed = order;
        }
        enrichOrdersForAdmin(List.of(refreshed));
        if (realtimeNotificationService != null) {
            realtimeNotificationService.notifyPatientPrescriptionDispensed(refreshed);
        }
        return refreshed;
    }

    private MedicalRecord requireDoctorOwnedRecord(Long recordId, Long doctorId) {
        MedicalRecord mr = medicalRecordMapper.selectById(recordId);
        if (mr == null) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_NOT_FOUND);
        }
        if (!Objects.equals(mr.getDoctorId(), doctorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限操作其他医生的病历处方");
        }
        return mr;
    }

    private void ensureRecordAndOrderMutable(MedicalRecord mr) {
        if (MedicalRecordServiceImpl.isEditWindowExpired(mr)) {
            throw new BusinessException(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED,
                    "病历已超过 24 小时可编辑期限，无法新增、修改或删除处方");
        }
        PrescriptionOrder order = findOrderByRecordId(mr.getId());
        if (order != null && !PrescriptionOrderStatus.UNPAID.matches(order.getStatus())) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_LOCKED);
        }
    }

    private void verifyRecordReadable(MedicalRecord mr, Long currentUserId, String currentRole) {
        boolean authorized =
                (AuthContext.ROLE_PATIENT.equals(currentRole) && Objects.equals(mr.getPatientId(), currentUserId))
                        || (AuthContext.ROLE_DOCTOR.equals(currentRole) && Objects.equals(mr.getDoctorId(), currentUserId));
        if (!authorized) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权限查看该处方");
        }
    }

    private int validateDays(Integer days) {
        if (days == null || days <= 0 || days > 365) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用药天数需在 1~365 天之间");
        }
        return days;
    }

    private int validateQuantity(Integer quantity) {
        int q = quantity == null ? 1 : quantity;
        if (q < 1 || q > 999) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "开药数量需在 1~999 之间");
        }
        return q;
    }

    private void validateStockForRecord(Long recordId, Medicine medicine, int requestedQty, Long excludePrescriptionId) {
        int stock = medicine.getStock() == null ? 0 : medicine.getStock();
        int existingSameMedQty = 0;
        List<Prescription> currentItems = listItemsByRecordId(recordId);
        for (Prescription item : currentItems) {
            if (excludePrescriptionId != null && Objects.equals(item.getId(), excludePrescriptionId)) {
                continue;
            }
            if (Objects.equals(item.getMedicineId(), medicine.getId())) {
                existingSameMedQty += (item.getQuantity() == null ? 1 : item.getQuantity());
            }
        }
        int totalNeeded = existingSameMedQty + requestedQty;
        if (totalNeeded > stock) {
            throw new BusinessException(ErrorCode.MEDICINE_OUT_OF_STOCK,
                    String.format("药品「%s」当前库存仅剩 %d，本处方合计需要 %d，无法开具", medicine.getName(), stock, totalNeeded));
        }
    }

    private PrescriptionOrder syncOrderForRecord(MedicalRecord mr) {
        List<Prescription> items = listItemsByRecordId(mr.getId());
        PrescriptionOrder existing = findOrderByRecordId(mr.getId());
        if (items.isEmpty()) {
            if (existing != null && PrescriptionOrderStatus.UNPAID.matches(existing.getStatus())) {
                prescriptionOrderMapper.deleteById(existing.getId());
            }
            return null;
        }

        BigDecimal totalAmount = calculateTotalAmount(items);
        if (existing == null) {
            PrescriptionOrder order = new PrescriptionOrder();
            order.setRecordId(mr.getId());
            order.setAppointmentId(mr.getAppointmentId());
            order.setPatientId(mr.getPatientId());
            order.setDoctorId(mr.getDoctorId());
            order.setTotalAmount(totalAmount);
            order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());
            order.setRefundStatus(RefundStatus.NONE.getCode());
            prescriptionOrderMapper.insert(order);
            return order;
        }
        existing.setTotalAmount(totalAmount);
        prescriptionOrderMapper.updateById(existing);
        return existing;
    }

    private List<Prescription> listItemsByRecordId(Long recordId) {
        List<Prescription> list = prescriptionMapper.selectList(
                new LambdaQueryWrapper<Prescription>()
                        .eq(Prescription::getRecordId, recordId)
                        .orderByAsc(Prescription::getId));
        return list == null ? Collections.emptyList() : list;
    }

    private PrescriptionOrder findOrderByRecordId(Long recordId) {
        return prescriptionOrderMapper.selectOne(
                new LambdaQueryWrapper<PrescriptionOrder>().eq(PrescriptionOrder::getRecordId, recordId));
    }

    private Consultation findConsultationByAppointmentId(Long appointmentId) {
        if (appointmentId == null) return null;
        List<Consultation> list = consultationMapper.selectList(
                new LambdaQueryWrapper<Consultation>()
                        .eq(Consultation::getAppointmentId, appointmentId)
                        .orderByDesc(Consultation::getCreateTime));
        return (list == null || list.isEmpty()) ? null : list.get(0);
    }

    private PrescriptionOrder buildTransientUnpaidOrder(MedicalRecord mr, List<Prescription> items) {
        PrescriptionOrder order = new PrescriptionOrder();
        order.setRecordId(mr.getId());
        order.setAppointmentId(mr.getAppointmentId());
        order.setPatientId(mr.getPatientId());
        order.setDoctorId(mr.getDoctorId());
        order.setTotalAmount(calculateTotalAmount(items));
        order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());
        order.setRefundStatus(RefundStatus.NONE.getCode());
        return order;
    }

    private void enrichSingleOrder(PrescriptionOrder order, MedicalRecord mr, List<Prescription> items) {
        order.setItems(items);
        order.setDiagnosis(mr.getDiagnosis());
        order.setPayMethodLabel(PayMethod.formatLabel(order.getPayMethod()));
        Consultation consultation = findConsultationByAppointmentId(mr.getAppointmentId());
        String consultStatus = consultation == null ? null : consultation.getStatus();
        order.setConsultationStatus(consultStatus);
        boolean canPay = PrescriptionOrderStatus.UNPAID.matches(order.getStatus())
                && ConsultationStatus.COMPLETED.matches(consultStatus)
                && !items.isEmpty();
        order.setCanPay(canPay);

        if (order.getDoctorId() != null) {
            Doctor doc = doctorMapper.selectById(order.getDoctorId());
            if (doc != null) {
                order.setDoctorName(doc.getName());
                if (doc.getDeptId() != null && departmentCacheService != null) {
                    order.setDepartmentName(loadDepartmentNameMap().get(doc.getDeptId()));
                }
            }
        }
        if (order.getPatientId() != null) {
            Patient patient = patientMapper.selectById(order.getPatientId());
            if (patient != null) {
                order.setPatientName(resolvePatientName(patient));
                order.setPatientPhone(patient.getPhone());
            }
        }
    }

    private void enrichOrdersForAdmin(List<PrescriptionOrder> orders) {
        if (orders == null || orders.isEmpty()) return;

        Set<Long> recordIds = orders.stream()
                .map(PrescriptionOrder::getRecordId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> patientIds = orders.stream()
                .map(PrescriptionOrder::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> doctorIds = orders.stream()
                .map(PrescriptionOrder::getDoctorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, List<Prescription>> itemsMap = new HashMap<>();
        if (!recordIds.isEmpty()) {
            List<Prescription> allItems = prescriptionMapper.selectList(
                    new LambdaQueryWrapper<Prescription>()
                            .in(Prescription::getRecordId, recordIds)
                            .orderByAsc(Prescription::getId));
            if (allItems != null) {
                for (Prescription p : allItems) {
                    if (p != null && p.getRecordId() != null) {
                        itemsMap.computeIfAbsent(p.getRecordId(), k -> new java.util.ArrayList<>()).add(p);
                    }
                }
            }
        }

        Map<Long, MedicalRecord> recordMap = new HashMap<>();
        if (!recordIds.isEmpty()) {
            List<MedicalRecord> records = medicalRecordMapper.selectBatchIds(recordIds);
            if (records != null) {
                for (MedicalRecord r : records) {
                    if (r != null && r.getId() != null) {
                        recordMap.put(r.getId(), r);
                    }
                }
            }
        }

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

        Map<Long, String> deptNameMap = loadDepartmentNameMap();
        for (PrescriptionOrder order : orders) {
            order.setItems(itemsMap.getOrDefault(order.getRecordId(), Collections.emptyList()));
            order.setPayMethodLabel(PayMethod.formatLabel(order.getPayMethod()));
            MedicalRecord mr = order.getRecordId() == null ? null : recordMap.get(order.getRecordId());
            if (mr != null) {
                order.setDiagnosis(mr.getDiagnosis());
            }
            Patient patient = order.getPatientId() == null ? null : patientMap.get(order.getPatientId());
            if (patient != null) {
                order.setPatientName(resolvePatientName(patient));
                order.setPatientPhone(patient.getPhone());
            }
            Doctor doctor = order.getDoctorId() == null ? null : doctorMap.get(order.getDoctorId());
            if (doctor != null) {
                order.setDoctorName(doctor.getName());
                if (doctor.getDeptId() != null) {
                    order.setDepartmentName(deptNameMap.get(doctor.getDeptId()));
                }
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

    private String resolvePatientName(Patient p) {
        if (p == null) return null;
        if (p.getName() != null && !p.getName().isBlank()) {
            return p.getName().trim();
        }
        return p.getPhone();
    }

    private BigDecimal calculateTotalAmount(List<Prescription> items) {
        BigDecimal total = BigDecimal.ZERO;
        for (Prescription item : items) {
            BigDecimal sub = item.getSubtotal();
            if (sub == null) {
                BigDecimal unit = normalizeMoney(item.getUnitPrice());
                int qty = item.getQuantity() == null ? 1 : item.getQuantity();
                sub = unit.multiply(BigDecimal.valueOf(qty));
            }
            total = total.add(sub);
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private TreeMap<Long, Integer> aggregateQuantitiesByMedicine(List<Prescription> items) {
        TreeMap<Long, Integer> map = new TreeMap<>();
        for (Prescription item : items) {
            if (item.getMedicineId() != null) {
                int qty = item.getQuantity() == null ? 1 : item.getQuantity();
                map.merge(item.getMedicineId(), qty, Integer::sum);
            }
        }
        return map;
    }

    private PayMethod resolvePayMethod(BigDecimal totalAmount, String rawPayMethod) {
        if (totalAmount.compareTo(BigDecimal.ZERO) == 0) {
            return PayMethod.FREE;
        }
        if (rawPayMethod == null || rawPayMethod.isBlank()) {
            return PayMethod.WECHAT;
        }
        PayMethod parsed = PayMethod.fromCode(rawPayMethod)
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "不支持的支付方式"));
        if (!PayMethod.isSelectableForPay(parsed)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前处方需选择微信支付、支付宝或医保个人账户结算");
        }
        return parsed;
    }

    private String generateTradeNo(Long orderId, LocalDateTime now) {
        long suffix = orderId == null ? 0L : Math.abs(orderId % 10000);
        return "RXPAY" + TRADE_TIME_FMT.format(now) + String.format("%04d", suffix);
    }

    /**
     * 生成医院药房窗口号风格的取药码：RX-yyMMdd-NNN（如 RX-261221-001，当日超 999 自动顺延为 4 位）。
     * 优先使用 Redis 每日原子自增；若 Redis 重启导致序号回退或 Redis 不可用，自动回源数据库当日最大序号校准。
     */
    private String generateUniquePickupCode(LocalDateTime now) {
        String datePart = PICKUP_DATE_FMT.format(now);
        String prefix = "RX-" + datePart + "-";
        String redisKey = RedisContents.PRESCRIPTION_PICKUP_SEQ_PREFIX + datePart;

        Long seq = tryIncrementRedisSequence(redisKey);
        if (seq != null) {
            String candidate = formatPickupCode(prefix, seq);
            if (!isPickupCodeTaken(candidate)) {
                return candidate;
            }
            // Redis 重启/清空导致当日序号回退：回源 DB 最大序号校准并同步回 Redis
            long syncedSeq = Math.max(seq, queryMaxDbSequence(prefix)) + 1;
            syncRedisSequence(redisKey, syncedSeq);
            for (int attempt = 0; attempt < 8; attempt++) {
                String retryCandidate = formatPickupCode(prefix, syncedSeq + attempt);
                if (!isPickupCodeTaken(retryCandidate)) {
                    if (attempt > 0) {
                        syncRedisSequence(redisKey, syncedSeq + attempt);
                    }
                    return retryCandidate;
                }
            }
        }

        // Redis 不可用时降级基于数据库当日最大序号顺延
        long dbBase = queryMaxDbSequence(prefix) + 1;
        for (int attempt = 0; attempt < 8; attempt++) {
            String candidate = formatPickupCode(prefix, dbBase + attempt);
            if (!isPickupCodeTaken(candidate)) {
                return candidate;
            }
        }
        return prefix + TRADE_TIME_FMT.format(now);
    }

    private Long tryIncrementRedisSequence(String redisKey) {
        if (stringRedisTemplate == null) {
            return null;
        }
        try {
            Long seq = stringRedisTemplate.opsForValue().increment(redisKey);
            if (seq != null && seq == 1L) {
                stringRedisTemplate.expire(redisKey, PICKUP_SEQ_TTL);
            }
            return seq;
        } catch (Exception e) {
            log.warn("Redis pickup sequence increment failed, fallback to DB | key={} | err={}", redisKey, e.getMessage());
            return null;
        }
    }

    private void syncRedisSequence(String redisKey, long seq) {
        if (stringRedisTemplate == null) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue().set(redisKey, String.valueOf(seq), PICKUP_SEQ_TTL);
        } catch (Exception e) {
            log.warn("Redis pickup sequence sync failed | key={} | err={}", redisKey, e.getMessage());
        }
    }

    private long queryMaxDbSequence(String prefix) {
        String latest = prescriptionOrderMapper.selectLatestPickupCodeByPrefix(prefix);
        if (latest == null || !latest.startsWith(prefix)) {
            return 0L;
        }
        String suffix = latest.substring(prefix.length()).trim();
        try {
            long parsed = Long.parseLong(suffix);
            return Math.max(0L, parsed);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private boolean isPickupCodeTaken(String candidate) {
        Long exists = prescriptionOrderMapper.selectCount(
                new LambdaQueryWrapper<PrescriptionOrder>().eq(PrescriptionOrder::getPickupCode, candidate));
        return exists != null && exists > 0;
    }

    private String formatPickupCode(String prefix, long seq) {
        return prefix + String.format("%03d", seq);
    }

    private BigDecimal normalizeMoney(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
