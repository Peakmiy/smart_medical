package com.example.smart_medical_system.enums;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class EnumsTest {

    @Test
    void appointmentStatus_helpersShouldWork() {
        assertTrue(AppointmentStatus.UNPAID.matches("UNPAID"));
        assertFalse(AppointmentStatus.UNPAID.matches("unpaid"));
        assertEquals(Optional.of(AppointmentStatus.COMPLETED), AppointmentStatus.fromCode("completed"));
        assertEquals(Optional.empty(), AppointmentStatus.fromCode("UNKNOWN"));

        assertTrue(AppointmentStatus.isCancellable("UNPAID"));
        assertTrue(AppointmentStatus.isCancellable("PAID"));
        assertFalse(AppointmentStatus.isCancellable("IN_PROGRESS"));
        assertFalse(AppointmentStatus.isCancellable("COMPLETED"));
        assertFalse(AppointmentStatus.isCancellable("CANCELLED"));

        assertTrue(AppointmentStatus.canWriteMedicalRecord("IN_PROGRESS"));
        assertTrue(AppointmentStatus.canWriteMedicalRecord("COMPLETED"));
        assertFalse(AppointmentStatus.canWriteMedicalRecord("PAID"));
    }

    @Test
    void consultationStatus_helpersShouldWork() {
        assertTrue(ConsultationStatus.IN_PROGRESS.matches("IN_PROGRESS"));
        assertEquals(Optional.of(ConsultationStatus.COMPLETED), ConsultationStatus.fromCode("COMPLETED"));
        assertEquals(Optional.empty(), ConsultationStatus.fromCode(null));
    }

    @Test
    void periodEnum_helpersShouldWork() {
        assertTrue(PeriodEnum.isValid("AM"));
        assertTrue(PeriodEnum.isValid("PM"));
        assertFalse(PeriodEnum.isValid("EVENING"));
        assertFalse(PeriodEnum.isValid(null));

        assertEquals(Optional.of(PeriodEnum.AM), PeriodEnum.parseFlexible("上午"));
        assertEquals(Optional.of(PeriodEnum.AM), PeriodEnum.parseFlexible("早"));
        assertEquals(Optional.of(PeriodEnum.PM), PeriodEnum.parseFlexible("pm"));
        assertEquals(Optional.empty(), PeriodEnum.parseFlexible("夜班"));

        assertEquals("上午", PeriodEnum.formatLabel("am"));
        assertEquals("下午", PeriodEnum.formatLabel("PM"));
        assertEquals("", PeriodEnum.formatLabel(null));
    }

    @Test
    void genderEnum_helpersShouldWork() {
        assertTrue(GenderEnum.isValid(0));
        assertTrue(GenderEnum.isValid(1));
        assertTrue(GenderEnum.isValid(2));
        assertFalse(GenderEnum.isValid(-1));
        assertFalse(GenderEnum.isValid(3));
        assertFalse(GenderEnum.isValid(null));
        assertEquals(Optional.of(GenderEnum.FEMALE), GenderEnum.fromCode(2));
    }

    @Test
    void senderType_helpersShouldWork() {
        assertTrue(SenderType.PATIENT.matches("PATIENT"));
        assertTrue(SenderType.DOCTOR.matches("DOCTOR"));
        assertEquals(Optional.of(SenderType.PATIENT), SenderType.fromCode("patient"));
        assertEquals(Optional.empty(), SenderType.fromCode("ADMIN"));
    }

    @Test
    void payMethodAndRefundStatus_helpersShouldWork() {
        assertEquals(Optional.of(PayMethod.WECHAT), PayMethod.fromCode("wechat"));
        assertEquals(Optional.of(PayMethod.MEDICAL_INSURANCE), PayMethod.fromCode("MEDICAL_INSURANCE"));
        assertEquals(Optional.empty(), PayMethod.fromCode("CASH"));
        assertTrue(PayMethod.isSelectableForPay(PayMethod.WECHAT));
        assertTrue(PayMethod.isSelectableForPay(PayMethod.ALIPAY));
        assertTrue(PayMethod.isSelectableForPay(PayMethod.MEDICAL_INSURANCE));
        assertFalse(PayMethod.isSelectableForPay(PayMethod.FREE));
        assertEquals("微信支付", PayMethod.formatLabel("WECHAT"));
        assertEquals("免费义诊", PayMethod.formatLabel("FREE"));

        assertTrue(RefundStatus.REFUNDED.matches("refunded"));
        assertEquals(Optional.of(RefundStatus.NONE), RefundStatus.fromCode("NONE"));
        assertEquals(Optional.empty(), RefundStatus.fromCode("UNKNOWN"));
    }
}
