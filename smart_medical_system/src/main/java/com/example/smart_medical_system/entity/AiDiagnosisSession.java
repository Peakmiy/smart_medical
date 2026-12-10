package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("ai_diagnosis_session")
public class AiDiagnosisSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private String title;
    private String threadId;
    private Integer messageCount;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}