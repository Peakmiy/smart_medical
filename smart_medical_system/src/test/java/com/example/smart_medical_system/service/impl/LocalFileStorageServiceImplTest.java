package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.UploadProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalFileStorageServiceImplTest {

    @TempDir
    Path tempDir;

    private LocalFileStorageServiceImpl createService(long avatarMaxBytes) {
        return createService(avatarMaxBytes, 5L * 1024 * 1024);
    }

    private LocalFileStorageServiceImpl createService(long avatarMaxBytes, long consultationMaxBytes) {
        UploadProperties props = new UploadProperties();
        props.setBaseDir(tempDir.toString());
        props.setUrlPrefix("/uploads");
        props.setAvatarMaxSizeBytes(avatarMaxBytes);
        props.setConsultationImageMaxSizeBytes(consultationMaxBytes);
        return new LocalFileStorageServiceImpl(props);
    }

    @Test
    void storeAvatar_savesValidPngAndReturnsRelativeUrl() {
        LocalFileStorageServiceImpl service = createService(2L * 1024 * 1024);
        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", pngBytes);

        String url = service.storeAvatar(file);

        assertTrue(url.startsWith("/uploads/avatars/"));
        assertTrue(url.endsWith(".png"));
        String relative = url.substring("/uploads/".length());
        Path saved = tempDir.resolve(relative);
        assertTrue(Files.exists(saved));
    }

    @Test
    void storeAvatar_rejectsFakePngWithTextContent() {
        LocalFileStorageServiceImpl service = createService(2L * 1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("file", "evil.png", "image/png", "not-an-image".getBytes());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeAvatar(file));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }

    @Test
    void storeAvatar_rejectsMismatchedExtensionAndMagicHeader() {
        LocalFileStorageServiceImpl service = createService(2L * 1024 * 1024);
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        MockMultipartFile file = new MockMultipartFile("file", "fake.png", "image/png", jpegBytes);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeAvatar(file));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }

    @Test
    void storeAvatar_rejectsOversizedFile() {
        LocalFileStorageServiceImpl service = createService(10L);
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", jpegBytes);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeAvatar(file));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }

    @Test
    void storeAvatar_rejectsUnsupportedExtension() {
        LocalFileStorageServiceImpl service = createService(2L * 1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("file", "icon.svg", "image/svg+xml", "<svg></svg>".getBytes());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.storeAvatar(file));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }

    @Test
    void storeConsultationImage_savesValidJpegUnderConsultationsDir() {
        LocalFileStorageServiceImpl service = createService(2L * 1024 * 1024, 5L * 1024 * 1024);
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        MockMultipartFile file = new MockMultipartFile("file", "report.jpeg", "image/jpeg", jpegBytes);

        String url = service.storeConsultationImage(file);

        assertTrue(url.startsWith("/uploads/consultations/"));
        assertTrue(url.endsWith(".jpg"));
        Path saved = tempDir.resolve(url.substring("/uploads/".length()));
        assertTrue(Files.exists(saved));
    }

    @Test
    void storeConsultationImage_usesConsultationSizeLimitIndependently() {
        LocalFileStorageServiceImpl service = createService(5L, 100L);
        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("file", "lesion.png", "image/png", pngBytes);

        String url = service.storeConsultationImage(file);
        assertTrue(url.startsWith("/uploads/consultations/"));

        LocalFileStorageServiceImpl tinyLimitService = createService(2L * 1024 * 1024, 8L);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> tinyLimitService.storeConsultationImage(file));
        assertEquals(ErrorCode.BAD_REQUEST.getCode(), ex.getCode());
    }
}
