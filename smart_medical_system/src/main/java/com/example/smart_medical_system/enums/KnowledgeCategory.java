package com.example.smart_medical_system.enums;

import java.util.Arrays;
import java.util.Optional;

/** 医疗 RAG 知识库文档分类枚举。 */
public enum KnowledgeCategory {
    TRIAGE_GUIDE("TRIAGE_GUIDE", "临床分诊指南"),
    DRUG_MANUAL("DRUG_MANUAL", "院内药品说明书"),
    HOSPITAL_GUIDE("HOSPITAL_GUIDE", "本院就医指南");

    private final String code;
    private final String label;

    KnowledgeCategory(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Optional<KnowledgeCategory> fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase();
        return Arrays.stream(values())
                .filter(c -> c.code.equals(normalized))
                .findFirst();
    }

    public static String labelOf(String code) {
        return fromCode(code).map(KnowledgeCategory::getLabel).orElse(code == null ? "" : code);
    }
}
