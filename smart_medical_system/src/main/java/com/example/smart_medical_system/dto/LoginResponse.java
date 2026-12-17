package com.example.smart_medical_system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class LoginResponse {
    private String accessToken;
    private String refreshToken;
    private Long userId;
    private String userName;
    private String role;
    private String avatar;

    public LoginResponse(String accessToken, String refreshToken, Long userId, String userName, String role) {
        this(accessToken, refreshToken, userId, userName, role, null);
    }
}
