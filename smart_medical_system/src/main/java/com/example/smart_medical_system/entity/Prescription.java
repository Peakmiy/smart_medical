package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("prescription")
public class Prescription {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    private Long medicineId;
    private String medicineName;
    private String specification;
    private String dosage;
    private String usageMethod;
    private Integer days;
    private String notes;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
