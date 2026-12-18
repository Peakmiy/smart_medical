package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;

    @PostMapping("/avatar")
    public Result<?> uploadAvatar(@RequestParam("file") MultipartFile file) {
        String url = fileStorageService.storeAvatar(file);
        return Result.ok(Map.of("url", url));
    }

    @PostMapping("/consultation-image")
    public Result<?> uploadConsultationImage(@RequestParam("file") MultipartFile file) {
        String url = fileStorageService.storeConsultationImage(file);
        return Result.ok(Map.of("url", url));
    }
}
