package com.example.smart_medical_system.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("chat_message")
public class ChatMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long consultationId;
    private String senderType;
    private Long senderId;
    private String content;
    private String imageUrl;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime sendTime;
    @TableField(exist = false)
    private String senderName;
}
