package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("appointment")
public class Appointment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long doctorId;
    private Long scheduleId;
    private LocalDate appointmentDate;
    private String period;
    private String status;
    private BigDecimal fee;
    private String payMethod;
    private String payTradeNo;
    private String refundStatus;
    private LocalDateTime refundTime;
    private String cancelReason;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    private LocalDateTime payTime;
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
}
