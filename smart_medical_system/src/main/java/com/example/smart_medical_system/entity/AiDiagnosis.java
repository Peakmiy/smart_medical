package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("ai_diagnosis")
public class AiDiagnosis {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long patientId;
    private Long sessionId;
    private String symptomsInput;
    private String aiResponse;
    private String sourcesJson;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
