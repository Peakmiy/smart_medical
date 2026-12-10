package com.example.smart_medical_system.dto;

import lombok.Data;

@Data
public class ChatMessageRequest {
    private String content;
    private String imageUrl;
}
