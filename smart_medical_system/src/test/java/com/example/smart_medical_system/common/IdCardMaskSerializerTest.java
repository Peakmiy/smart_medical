package com.example.smart_medical_system.common;

import com.example.smart_medical_system.entity.Patient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IdCardMaskSerializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mask_handlesStandard18And15DigitIdCards() {
        assertEquals("110101********1234", IdCardMaskSerializer.mask("110101199101011234"));
        assertEquals("110101*****1234", IdCardMaskSerializer.mask("110101910101234"));
    }

    @Test
    void mask_handlesEdgeCasesSafely() {
        assertNull(IdCardMaskSerializer.mask(null));
        assertEquals("", IdCardMaskSerializer.mask("   "));
        assertEquals("12****78", IdCardMaskSerializer.mask("12345678"));
        assertEquals("****", IdCardMaskSerializer.mask("1234"));
    }

    @Test
    void patientJsonSerialization_masksIdCardAndOmitsPassword() throws Exception {
        Patient patient = new Patient();
        patient.setId(1L);
        patient.setPhone("13800001001");
        patient.setPassword("secret-hash");
        patient.setIdCard("110101199101011234");

        String json = objectMapper.writeValueAsString(patient);

        assertTrue(json.contains("\"idCard\":\"110101********1234\""));
        assertFalse(json.contains("110101199101011234"));
        assertFalse(json.contains("secret-hash"));
    }
}
