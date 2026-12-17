package com.example.smart_medical_system.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IdCardValidatorTest {

    @Test
    void normalizeAndValidate_acceptsValidIdCardAndUppercasesX() {
        // 标准校验码为 X 的 18 位身份证号：11010519491231002X
        assertEquals("11010519491231002X", IdCardValidator.normalizeAndValidate(" 11010519491231002x "));
        // 校验码为数字：110101199003077651
        assertEquals("110101199003077651", IdCardValidator.normalizeAndValidate("110101199003077651"));
    }

    @Test
    void normalizeAndValidate_returnsEmptyForBlankAndNullForNull() {
        assertNull(IdCardValidator.normalizeAndValidate(null));
        assertEquals("", IdCardValidator.normalizeAndValidate("   "));
    }

    @Test
    void normalizeAndValidate_rejectsInvalidChecksumOrDateOrFormat() {
        // 校验位错误
        assertThrows(BusinessException.class, () -> IdCardValidator.normalizeAndValidate("110105194912310021"));
        // 非法日期（2月30日）
        assertThrows(BusinessException.class, () -> IdCardValidator.normalizeAndValidate("110101199002307652"));
        // 长度不足 / 掩码字符串
        assertThrows(BusinessException.class, () -> IdCardValidator.normalizeAndValidate("110101********1234"));
        assertThrows(BusinessException.class, () -> IdCardValidator.normalizeAndValidate("123456"));
    }
}
