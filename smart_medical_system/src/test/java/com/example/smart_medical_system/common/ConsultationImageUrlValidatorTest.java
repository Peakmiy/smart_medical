package com.example.smart_medical_system.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConsultationImageUrlValidatorTest {

    @Test
    void normalizeAndValidate_acceptsValidConsultationPaths() {
        assertNull(ConsultationImageUrlValidator.normalizeAndValidate(null));
        assertNull(ConsultationImageUrlValidator.normalizeAndValidate("   "));
        assertEquals("/uploads/consultations/202612/abc123.png",
                ConsultationImageUrlValidator.normalizeAndValidate(" /uploads/consultations/202612/abc123.png "));
        assertEquals("/uploads/consultations/202612/report.JPG",
                ConsultationImageUrlValidator.normalizeAndValidate("/uploads/consultations/202612/report.JPG"));
        assertEquals("/static/uploads/consultations/202612/img.webp",
                ConsultationImageUrlValidator.normalizeAndValidate("/static/uploads/consultations/202612/img.webp", "/static/uploads/"));
    }

    @Test
    void normalizeAndValidate_rejectsExternalUrlsOtherDirsAndTraversal() {
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("https://example.com/a.png"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("javascript:alert(1)"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("/uploads/avatars/202612/a.png"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("/uploads/consultations/../avatars/a.png"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("/uploads/consultations/202612/a.png?token=1"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("/uploads/consultations/202612/a.svg"));
        assertThrows(BusinessException.class,
                () -> ConsultationImageUrlValidator.normalizeAndValidate("/uploads/consultations/202612/a b.png"));
    }
}
