package com.example.smart_medical_system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.Consultation;
import com.example.smart_medical_system.entity.MedicalRecord;
import com.example.smart_medical_system.entity.Medicine;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.entity.PrescriptionOrder;
import com.example.smart_medical_system.enums.PrescriptionOrderStatus;
import com.example.smart_medical_system.mapper.ConsultationMapper;
import com.example.smart_medical_system.mapper.DoctorMapper;
import com.example.smart_medical_system.mapper.MedicalRecordMapper;
import com.example.smart_medical_system.mapper.MedicineMapper;
import com.example.smart_medical_system.mapper.PatientMapper;
import com.example.smart_medical_system.mapper.PrescriptionMapper;
import com.example.smart_medical_system.mapper.PrescriptionOrderMapper;
import com.example.smart_medical_system.service.DepartmentCacheService;
import com.example.smart_medical_system.service.RealtimeNotificationService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PrescriptionServiceImplTest {

    @Mock
    private PrescriptionMapper prescriptionMapper;
    @Mock
    private PrescriptionOrderMapper prescriptionOrderMapper;
    @Mock
    private MedicalRecordMapper medicalRecordMapper;
    @Mock
    private MedicineMapper medicineMapper;
    @Mock
    private ConsultationMapper consultationMapper;
    @Mock
    private PatientMapper patientMapper;
    @Mock
    private DoctorMapper doctorMapper;
    @Mock
    private DepartmentCacheService departmentCacheService;
    @Mock
    private RealtimeNotificationService realtimeNotificationService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @InjectMocks
    private PrescriptionServiceImpl prescriptionService;

    @BeforeAll
    static void initMeta() {
        Configuration config = new Configuration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(config, "");
        TableInfoHelper.initTableInfo(assistant, MedicalRecord.class);
        TableInfoHelper.initTableInfo(assistant, Medicine.class);
        TableInfoHelper.initTableInfo(assistant, Prescription.class);
        TableInfoHelper.initTableInfo(assistant, PrescriptionOrder.class);
        TableInfoHelper.initTableInfo(assistant, Consultation.class);
    }

    private MedicalRecord activeRecord() {
        MedicalRecord mr = new MedicalRecord();
        mr.setId(10L);
        mr.setAppointmentId(100L);
        mr.setPatientId(20L);
        mr.setDoctorId(30L);
        mr.setDiagnosis("上呼吸道感染");
        mr.setCreateTime(LocalDateTime.now().minusHours(2));
        return mr;
    }

    private Medicine sampleMedicine(Long id, String name, BigDecimal price, int stock, int status) {
        Medicine m = new Medicine();
        m.setId(id);
        m.setName(name);
        m.setSpecification("0.25g×24粒");
        m.setReferencePrice(price);
        m.setStock(stock);
        m.setStatus(status);
        return m;
    }

    @Test
    void create_snapshotsPriceAndCreatesUnpaidOrder() {
        MedicalRecord mr = activeRecord();
        Medicine med = sampleMedicine(1L, "阿莫西林胶囊", new BigDecimal("12.50"), 50, 1);

        PrescriptionRequest req = new PrescriptionRequest();
        req.setRecordId(10L);
        req.setMedicineId(1L);
        req.setDosage("2粒");
        req.setUsageMethod("口服，每日三次");
        req.setDays(5);
        req.setQuantity(2);

        Prescription persisted = new Prescription();
        persisted.setId(101L);
        persisted.setRecordId(10L);
        persisted.setMedicineId(1L);
        persisted.setQuantity(2);
        persisted.setUnitPrice(new BigDecimal("12.50"));
        persisted.setSubtotal(new BigDecimal("25.00"));

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(medicineMapper.selectById(1L)).thenReturn(med);
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(Collections.emptyList())
                .thenReturn(List.of(persisted));

        Prescription created = prescriptionService.create(30L, req);

        assertEquals(new BigDecimal("12.50"), created.getUnitPrice());
        assertEquals(new BigDecimal("25.00"), created.getSubtotal());
        assertEquals(2, created.getQuantity());
        verify(prescriptionMapper).insert(any(Prescription.class));

        ArgumentCaptor<PrescriptionOrder> orderCaptor = ArgumentCaptor.forClass(PrescriptionOrder.class);
        verify(prescriptionOrderMapper).insert(orderCaptor.capture());
        assertEquals(new BigDecimal("25.00"), orderCaptor.getValue().getTotalAmount());
        assertEquals(PrescriptionOrderStatus.UNPAID.getCode(), orderCaptor.getValue().getStatus());
    }

    @Test
    void create_rejectsOffShelfMedicine() {
        MedicalRecord mr = activeRecord();
        Medicine offShelf = sampleMedicine(2L, "停产药", new BigDecimal("10.00"), 10, 0);

        PrescriptionRequest req = new PrescriptionRequest();
        req.setRecordId(10L);
        req.setMedicineId(2L);
        req.setDays(3);
        req.setQuantity(1);

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(medicineMapper.selectById(2L)).thenReturn(offShelf);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> prescriptionService.create(30L, req));
        assertEquals(ErrorCode.MEDICINE_OFF_SHELF.getCode(), ex.getCode());
        verify(prescriptionMapper, never()).insert(any(Prescription.class));
    }

    @Test
    void create_rejectsWhenExceedingStock() {
        MedicalRecord mr = activeRecord();
        Medicine lowStock = sampleMedicine(1L, "布洛芬", new BigDecimal("18.00"), 2, 1);

        PrescriptionRequest req = new PrescriptionRequest();
        req.setRecordId(10L);
        req.setMedicineId(1L);
        req.setDays(5);
        req.setQuantity(3);

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(medicineMapper.selectById(1L)).thenReturn(lowStock);
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> prescriptionService.create(30L, req));
        assertEquals(ErrorCode.MEDICINE_OUT_OF_STOCK.getCode(), ex.getCode());
    }

    @Test
    void create_rejectsWhenMedicalRecordEditWindowExpired() {
        MedicalRecord expired = activeRecord();
        expired.setCreateTime(LocalDateTime.now().minusHours(25));

        PrescriptionRequest req = new PrescriptionRequest();
        req.setRecordId(10L);
        req.setMedicineId(1L);
        req.setDays(3);

        when(medicalRecordMapper.selectById(10L)).thenReturn(expired);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> prescriptionService.create(30L, req));
        assertEquals(ErrorCode.MEDICAL_RECORD_EDIT_EXPIRED.getCode(), ex.getCode());
    }

    @Test
    void update_rejectsWhenOrderAlreadyPaid() {
        MedicalRecord mr = activeRecord();
        Prescription existing = new Prescription();
        existing.setId(55L);
        existing.setRecordId(10L);
        existing.setMedicineId(1L);

        PrescriptionOrder paidOrder = new PrescriptionOrder();
        paidOrder.setId(9L);
        paidOrder.setRecordId(10L);
        paidOrder.setStatus(PrescriptionOrderStatus.PAID.getCode());

        PrescriptionRequest req = new PrescriptionRequest();
        req.setMedicineId(1L);
        req.setDays(3);
        req.setQuantity(1);

        when(prescriptionMapper.selectById(55L)).thenReturn(existing);
        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(paidOrder);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> prescriptionService.update(55L, 30L, req));
        assertEquals(ErrorCode.PRESCRIPTION_LOCKED.getCode(), ex.getCode());
    }

    @Test
    void delete_removesEmptyUnpaidOrderWhenLastItemDeleted() {
        MedicalRecord mr = activeRecord();
        Prescription existing = new Prescription();
        existing.setId(56L);
        existing.setRecordId(10L);

        PrescriptionOrder unpaidOrder = new PrescriptionOrder();
        unpaidOrder.setId(12L);
        unpaidOrder.setRecordId(10L);
        unpaidOrder.setStatus(PrescriptionOrderStatus.UNPAID.getCode());

        when(prescriptionMapper.selectById(56L)).thenReturn(existing);
        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(unpaidOrder);
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        prescriptionService.delete(56L, 30L);

        verify(prescriptionMapper).deleteById(56L);
        verify(prescriptionOrderMapper).deleteById(12L);
    }

    @Test
    void payOrder_rejectsWhenConsultationStillInProgress() {
        MedicalRecord mr = activeRecord();
        Consultation inProgress = new Consultation();
        inProgress.setId(1L);
        inProgress.setAppointmentId(100L);
        inProgress.setStatus("IN_PROGRESS");

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(consultationMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(inProgress));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> prescriptionService.payOrder(10L, 20L, "WECHAT"));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        verify(medicineMapper, never()).deductStock(any(), eq(1));
    }

    @Test
    void payOrder_deductsStockAtomicallyAndGeneratesPickupCode() {
        MedicalRecord mr = activeRecord();
        Consultation completed = new Consultation();
        completed.setId(1L);
        completed.setAppointmentId(100L);
        completed.setStatus("COMPLETED");

        Prescription item1 = new Prescription();
        item1.setId(1L);
        item1.setRecordId(10L);
        item1.setMedicineId(5L);
        item1.setMedicineName("阿莫西林胶囊");
        item1.setQuantity(2);
        item1.setUnitPrice(new BigDecimal("12.50"));
        item1.setSubtotal(new BigDecimal("25.00"));

        PrescriptionOrder order = new PrescriptionOrder();
        order.setId(77L);
        order.setRecordId(10L);
        order.setAppointmentId(100L);
        order.setPatientId(20L);
        order.setDoctorId(30L);
        order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());

        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(consultationMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(completed));
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(item1));
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order);
        when(medicineMapper.deductStock(5L, 2)).thenReturn(1);
        when(prescriptionOrderMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(prescriptionOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(prescriptionOrderMapper.selectById(77L)).thenReturn(null);

        PrescriptionOrder paid = prescriptionService.payOrder(10L, 20L, "ALIPAY");

        String todayPrefix = "RX-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd")) + "-";
        assertEquals(PrescriptionOrderStatus.PAID.getCode(), paid.getStatus());
        assertEquals("ALIPAY", paid.getPayMethod());
        assertEquals(todayPrefix + "001", paid.getPickupCode());
        verify(medicineMapper).deductStock(5L, 2);
        verify(stringRedisTemplate).expire(anyString(), eq(Duration.ofDays(2)));
    }

    @Test
    void payOrder_reconcilesPickupSequenceFromDbWhenRedisFlushed() {
        MedicalRecord mr = activeRecord();
        Consultation completed = new Consultation();
        completed.setId(1L);
        completed.setAppointmentId(100L);
        completed.setStatus("COMPLETED");

        Prescription item1 = new Prescription();
        item1.setId(1L);
        item1.setRecordId(10L);
        item1.setMedicineId(5L);
        item1.setMedicineName("阿莫西林胶囊");
        item1.setQuantity(1);
        item1.setUnitPrice(new BigDecimal("12.50"));
        item1.setSubtotal(new BigDecimal("12.50"));

        PrescriptionOrder order = new PrescriptionOrder();
        order.setId(79L);
        order.setRecordId(10L);
        order.setAppointmentId(100L);
        order.setPatientId(20L);
        order.setDoctorId(30L);
        order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());

        String todayPrefix = "RX-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd")) + "-";

        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(consultationMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(completed));
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(item1));
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order);
        when(medicineMapper.deductStock(5L, 1)).thenReturn(1);
        // 001 已被占用，回源查到数据库最大为 005，应校准生成 006
        when(prescriptionOrderMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(1L, 0L);
        when(prescriptionOrderMapper.selectLatestPickupCodeByPrefix(todayPrefix)).thenReturn(todayPrefix + "005");
        when(prescriptionOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(prescriptionOrderMapper.selectById(79L)).thenReturn(null);

        PrescriptionOrder paid = prescriptionService.payOrder(10L, 20L, "WECHAT");

        assertEquals(todayPrefix + "006", paid.getPickupCode());
        verify(valueOps).set(anyString(), eq("6"), eq(Duration.ofDays(2)));
    }

    @Test
    void payOrder_fallsBackToDbSequenceWhenRedisUnavailable() {
        MedicalRecord mr = activeRecord();
        Consultation completed = new Consultation();
        completed.setId(1L);
        completed.setAppointmentId(100L);
        completed.setStatus("COMPLETED");

        Prescription item1 = new Prescription();
        item1.setId(1L);
        item1.setRecordId(10L);
        item1.setMedicineId(5L);
        item1.setMedicineName("阿莫西林胶囊");
        item1.setQuantity(1);
        item1.setUnitPrice(new BigDecimal("12.50"));
        item1.setSubtotal(new BigDecimal("12.50"));

        PrescriptionOrder order = new PrescriptionOrder();
        order.setId(81L);
        order.setRecordId(10L);
        order.setAppointmentId(100L);
        order.setPatientId(20L);
        order.setDoctorId(30L);
        order.setStatus(PrescriptionOrderStatus.UNPAID.getCode());

        String todayPrefix = "RX-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd")) + "-";

        when(stringRedisTemplate.opsForValue()).thenThrow(new RuntimeException("Redis down"));
        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(consultationMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(completed));
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(item1));
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(order);
        when(medicineMapper.deductStock(5L, 1)).thenReturn(1);
        when(prescriptionOrderMapper.selectLatestPickupCodeByPrefix(todayPrefix)).thenReturn(todayPrefix + "009");
        when(prescriptionOrderMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        when(prescriptionOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(prescriptionOrderMapper.selectById(81L)).thenReturn(null);

        PrescriptionOrder paid = prescriptionService.payOrder(10L, 20L, "WECHAT");

        assertEquals(todayPrefix + "010", paid.getPickupCode());
    }

    @Test
    void refundOrder_restoresStockAndTransitionsToUnpaid() {
        MedicalRecord mr = activeRecord();
        PrescriptionOrder paidOrder = new PrescriptionOrder();
        paidOrder.setId(78L);
        paidOrder.setRecordId(10L);
        paidOrder.setPatientId(20L);
        paidOrder.setStatus(PrescriptionOrderStatus.PAID.getCode());

        Prescription item1 = new Prescription();
        item1.setId(1L);
        item1.setRecordId(10L);
        item1.setMedicineId(5L);
        item1.setQuantity(2);

        when(medicalRecordMapper.selectById(10L)).thenReturn(mr);
        when(prescriptionOrderMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(paidOrder);
        when(prescriptionOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(item1));
        when(prescriptionOrderMapper.selectById(78L)).thenReturn(null);

        PrescriptionOrder refunded = prescriptionService.refundOrder(10L, 20L);

        assertEquals(PrescriptionOrderStatus.UNPAID.getCode(), refunded.getStatus());
        assertEquals("REFUNDED", refunded.getRefundStatus());
        verify(medicineMapper).restoreStock(5L, 2);
    }

    @Test
    void dispenseOrder_marksDispensedAndNotifiesPatient() {
        PrescriptionOrder paidOrder = new PrescriptionOrder();
        paidOrder.setId(80L);
        paidOrder.setRecordId(10L);
        paidOrder.setAppointmentId(100L);
        paidOrder.setPatientId(20L);
        paidOrder.setDoctorId(30L);
        paidOrder.setPickupCode("RX1218ABCD");
        paidOrder.setStatus(PrescriptionOrderStatus.PAID.getCode());

        when(prescriptionOrderMapper.selectById(80L)).thenReturn(paidOrder, (PrescriptionOrder) null);
        when(prescriptionOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(prescriptionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(Collections.emptyList());

        PrescriptionOrder result = prescriptionService.dispenseOrder(80L, 1L);

        assertEquals(PrescriptionOrderStatus.DISPENSED.getCode(), result.getStatus());
        verify(realtimeNotificationService).notifyPatientPrescriptionDispensed(result);
    }
}
