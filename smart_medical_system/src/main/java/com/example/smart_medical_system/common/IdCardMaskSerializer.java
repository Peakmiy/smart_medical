package com.example.smart_medical_system.common;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

/**
 * 身份证号脱敏序列化器：对外 JSON 响应自动隐藏中间位，避免敏感个人信息明文暴露。
 */
public class IdCardMaskSerializer extends JsonSerializer<String> {

    @Override
    public void serialize(String value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        gen.writeString(mask(value));
    }

    public static String mask(String idCard) {
        if (idCard == null) {
            return null;
        }
        String trimmed = idCard.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        int len = trimmed.length();
        if (len >= 15) {
            return trimmed.substring(0, 6) + "*".repeat(len - 10) + trimmed.substring(len - 4);
        }
        if (len > 4) {
            return trimmed.substring(0, 2) + "*".repeat(len - 4) + trimmed.substring(len - 2);
        }
        return "*".repeat(len);
    }
}
