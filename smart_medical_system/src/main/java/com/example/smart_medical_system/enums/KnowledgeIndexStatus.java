package com.example.smart_medical_system.enums;

import java.util.Arrays;
import java.util.Optional;

/** 医疗 RAG 知识库文档向量索引状态。 */
public enum KnowledgeIndexStatus {
    PENDING("PENDING", "待索引"),
    INDEXED("INDEXED", "已索引"),
    FAILED("FAILED", "索引失败");

    private final String code;
    private final String label;

    KnowledgeIndexStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Optional<KnowledgeIndexStatus> fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase();
        return Arrays.stream(values())
                .filter(s -> s.code.equals(normalized))
                .findFirst();
    }
}
