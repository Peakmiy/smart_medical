package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("consultation")
public class Consultation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long appointmentId;
    private Long patientId;
    private Long doctorId;
    private String status;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableField(exist = false)
    private String patientName;
    @TableField(exist = false)
    private Integer patientGender;
    @TableField(exist = false)
    private Integer patientAge;
    @TableField(exist = false)
    private String patientAvatar;
    @TableField(exist = false)
    private String doctorName;
    @TableField(exist = false)
    private String doctorTitle;
    @TableField(exist = false)
    private String doctorAvatar;
    @TableField(exist = false)
    private String departmentName;
    @TableField(exist = false)
    private java.time.LocalDate appointmentDate;
    @TableField(exist = false)
    private String appointmentPeriod;
    @TableField(exist = false)
    private String chiefComplaint;
    @TableField(exist = false)
    private String diagnosis;
    @TableField(exist = false)
    private Boolean hasMedicalRecord;
    @TableField(exist = false)
    private Integer prescriptionCount;
    @TableField(exist = false)
    private String prescriptionOrderStatus;
    @TableField(exist = false)
    private java.math.BigDecimal prescriptionTotalAmount;
    @TableField(exist = false)
    private String prescriptionPickupCode;
}
