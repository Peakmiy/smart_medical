package com.example.smart_medical_system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.smart_medical_system.dto.PrescriptionRequest;
import com.example.smart_medical_system.entity.Prescription;
import com.example.smart_medical_system.entity.PrescriptionOrder;

import java.util.List;

public interface PrescriptionService {

    Prescription create(Long doctorId, PrescriptionRequest req);

    Prescription update(Long id, Long doctorId, PrescriptionRequest req);

    void delete(Long id, Long doctorId);

    List<Prescription> getByRecordId(Long recordId, Long currentUserId, String currentRole);

    PrescriptionOrder getOrderByRecordId(Long recordId, Long currentUserId, String currentRole);

    PrescriptionOrder payOrder(Long recordId, Long patientId, String payMethod);

    PrescriptionOrder refundOrder(Long recordId, Long patientId);

    Page<PrescriptionOrder> listOrdersForAdmin(String status, String keyword, int page, int size);

    PrescriptionOrder getOrderDetailForAdmin(Long orderId);

    PrescriptionOrder dispenseOrder(Long orderId, Long adminId);
}
