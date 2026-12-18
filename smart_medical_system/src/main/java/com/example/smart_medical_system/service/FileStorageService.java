package com.example.smart_medical_system.service;

import org.springframework.web.multipart.MultipartFile;

public interface FileStorageService {

    /**
     * 校验并保存用户/医生头像文件，返回对外可访问的相对 URL（如 /uploads/avatars/202612/xxx.png）。
     */
    String storeAvatar(MultipartFile file);

    /**
     * 校验并保存在线问诊图片，返回对外可访问的相对 URL（如 /uploads/consultations/202612/xxx.png）。
     */
    String storeConsultationImage(MultipartFile file);
}
