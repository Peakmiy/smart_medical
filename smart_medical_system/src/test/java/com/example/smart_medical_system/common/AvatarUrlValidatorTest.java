package com.example.smart_medical_system.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AvatarUrlValidatorTest {

    @Test
    void normalizeAndValidate_acceptsUploadsAndHttpUrls() {
        assertNull(AvatarUrlValidator.normalizeAndValidate(null));
        assertEquals("", AvatarUrlValidator.normalizeAndValidate("   "));
        assertEquals("/uploads/avatars/202612/abc.png",
                AvatarUrlValidator.normalizeAndValidate(" /uploads/avatars/202612/abc.png "));
        assertEquals("https://example.com/a.jpg",
                AvatarUrlValidator.normalizeAndValidate("https://example.com/a.jpg"));
    }

    @Test
    void normalizeAndValidate_rejectsDangerousProtocolsAndPathTraversal() {
        assertThrows(BusinessException.class, () -> AvatarUrlValidator.normalizeAndValidate("javascript:alert(1)"));
        assertThrows(BusinessException.class, () -> AvatarUrlValidator.normalizeAndValidate("/uploads/../etc/passwd"));
        assertThrows(BusinessException.class, () -> AvatarUrlValidator.normalizeAndValidate("data:image/png;base64,AAA"));
        assertThrows(BusinessException.class, () -> AvatarUrlValidator.normalizeAndValidate("ftp://example.com/a.png"));
    }
}
