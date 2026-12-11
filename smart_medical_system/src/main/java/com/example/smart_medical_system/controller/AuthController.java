package com.example.smart_medical_system.controller;

import com.example.smart_medical_system.common.Result;
import com.example.smart_medical_system.config.AuthContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** 退出当前登录端（立即在 Redis 中注销当前 token） */
    @PostMapping("/logout")
    public Result<?> logout() {
        AuthContext.logoutCurrent();
        return Result.ok("已退出登录");
    }
}
