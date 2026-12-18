package com.example.smart_medical_system.service.impl;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import com.example.smart_medical_system.config.UploadProperties;
import com.example.smart_medical_system.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LocalFileStorageServiceImpl implements FileStorageService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Map<String, Set<String>> CONTENT_TYPE_TO_TYPES = Map.of(
            "image/jpeg", Set.of("jpg"),
            "image/jpg", Set.of("jpg"),
            "image/png", Set.of("png"),
            "image/webp", Set.of("webp")
    );

    private final UploadProperties uploadProperties;

    @Override
    public String storeAvatar(MultipartFile file) {
        return storeImage(file, "avatars", uploadProperties.getEffectiveAvatarMaxSizeBytes(), "头像图片");
    }

    @Override
    public String storeConsultationImage(MultipartFile file) {
        return storeImage(file, "consultations", uploadProperties.getEffectiveConsultationImageMaxSizeBytes(), "问诊图片");
    }

    private String storeImage(MultipartFile file, String categoryDir, long maxBytes, String label) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择要上传的" + label);
        }
        if (file.getSize() > maxBytes) {
            long maxMb = Math.max(1L, maxBytes / (1024 * 1024));
            throw new BusinessException(ErrorCode.BAD_REQUEST, label + "不能超过 " + maxMb + "MB");
        }

        String originalName = file.getOriginalFilename();
        String ext = extractExtension(originalName);
        if (ext == null || !ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 JPG、PNG、WEBP 格式的" + label);
        }

        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()) {
            String normalizedCt = contentType.trim().toLowerCase(Locale.ROOT);
            int semiIdx = normalizedCt.indexOf(';');
            if (semiIdx >= 0) {
                normalizedCt = normalizedCt.substring(0, semiIdx).trim();
            }
            if (!CONTENT_TYPE_TO_TYPES.containsKey(normalizedCt)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的图片文件类型，请上传 JPG、PNG 或 WEBP 图片");
            }
        }

        String detectedType = detectImageType(file);
        if (detectedType == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文件内容不是有效的 JPG、PNG 或 WEBP 图片");
        }
        String normalizedExt = "jpeg".equals(ext) ? "jpg" : ext;
        if (!detectedType.equals(normalizedExt)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "图片文件扩展名与实际格式不匹配");
        }
        if (contentType != null && !contentType.isBlank()) {
            String normalizedCt = contentType.trim().toLowerCase(Locale.ROOT);
            int semiIdx = normalizedCt.indexOf(';');
            if (semiIdx >= 0) {
                normalizedCt = normalizedCt.substring(0, semiIdx).trim();
            }
            Set<String> expectedTypes = CONTENT_TYPE_TO_TYPES.get(normalizedCt);
            if (expectedTypes != null && !expectedTypes.contains(detectedType)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "图片文件类型声明与实际内容不匹配");
            }
        }

        String monthFolder = LocalDate.now().format(MONTH_FMT);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + detectedType;
        Path basePath = uploadProperties.resolveBasePath();
        Path targetDir = basePath.resolve(categoryDir).resolve(monthFolder).normalize();
        Path targetFile = targetDir.resolve(filename).normalize();
        if (!targetFile.startsWith(basePath)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "非法的文件存储路径");
        }

        try {
            Files.createDirectories(targetDir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("Failed to store {} file | target={}", categoryDir, targetFile, e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, label + "保存失败，请稍后重试");
        }

        return uploadProperties.getNormalizedUrlPrefix() + "/" + categoryDir + "/" + monthFolder + "/" + filename;
    }

    private String extractExtension(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        String cleanName = filename.replace('\\', '/');
        int slashIdx = cleanName.lastIndexOf('/');
        if (slashIdx >= 0) {
            cleanName = cleanName.substring(slashIdx + 1);
        }
        int dotIdx = cleanName.lastIndexOf('.');
        if (dotIdx <= 0 || dotIdx == cleanName.length() - 1) {
            return null;
        }
        return cleanName.substring(dotIdx + 1).trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 通过文件头魔数识别真实图片类型，防止伪造扩展名上传非图片文件。
     */
    private String detectImageType(MultipartFile file) {
        byte[] header = new byte[12];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(header, 0, header.length);
        } catch (IOException e) {
            log.warn("Failed to read uploaded file header: {}", e.getMessage());
            return null;
        }
        if (read < 3) {
            return null;
        }
        // JPEG: FF D8 FF
        if ((header[0] & 0xFF) == 0xFF
                && (header[1] & 0xFF) == 0xD8
                && (header[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (read >= 8
                && (header[0] & 0xFF) == 0x89
                && header[1] == 0x50
                && header[2] == 0x4E
                && header[3] == 0x47
                && header[4] == 0x0D
                && header[5] == 0x0A
                && header[6] == 0x1A
                && header[7] == 0x0A) {
            return "png";
        }
        // WEBP: "RIFF" .... "WEBP"
        if (read >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
