package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName("prescription_order")
public class PrescriptionOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    private Long appointmentId;
    private Long patientId;
    private Long doctorId;
    private BigDecimal totalAmount;
    private String status;
    private String payMethod;
    private String payTradeNo;
    private LocalDateTime payTime;
    private String refundStatus;
    private LocalDateTime refundTime;
    private String pickupCode;
    private LocalDateTime dispenseTime;
    private Long dispensedBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private String patientName;
    @TableField(exist = false)
    private String patientPhone;
    @TableField(exist = false)
    private String doctorName;
    @TableField(exist = false)
    private String departmentName;
    @TableField(exist = false)
    private String diagnosis;
    @TableField(exist = false)
    private String consultationStatus;
    @TableField(exist = false)
    private Boolean canPay;
    @TableField(exist = false)
    private String payMethodLabel;
    @TableField(exist = false)
    private List<Prescription> items;
}
