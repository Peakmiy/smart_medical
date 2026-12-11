package com.example.smart_medical_system.config;

import cn.dev33.satoken.stp.StpUtil;

/**
 * Sa-Token 统一身份上下文工具。
 * 采用复合 loginId（ROLE:userId，如 PATIENT:1 / DOCTOR:1 / ADMIN:1）隔离三端账号主键冲突。
 */
public final class AuthContext {
    public static final String ROLE_PATIENT = "PATIENT";
    public static final String ROLE_DOCTOR = "DOCTOR";
    public static final String ROLE_ADMIN = "ADMIN";

    private AuthContext() {}

    public record Principal(Long userId, String role) {}

    public static String buildLoginId(String role, Long userId) {
        return role.toUpperCase() + ":" + userId;
    }

    /** 执行登录并返回签发的 Sa-Token 字符串 */
    public static String login(String role, Long userId) {
        StpUtil.login(buildLoginId(role, userId));
        return StpUtil.getTokenValue();
    }

    /** 获取当前登录用户 ID */
    public static Long getCurrentUserId() {
        Principal p = parseLoginId(StpUtil.getLoginIdAsString());
        if (p == null) {
            throw new IllegalStateException("无效的登录身份标识");
        }
        return p.userId();
    }

    /** 获取当前登录用户角色（PATIENT / DOCTOR / ADMIN） */
    public static String getCurrentRole() {
        Principal p = parseLoginId(StpUtil.getLoginIdAsString());
        if (p == null) {
            throw new IllegalStateException("无效的登录身份标识");
        }
        return p.role();
    }

    /** 注销当前请求对应的单个 token */
    public static void logoutCurrent() {
        if (StpUtil.isLogin()) {
            StpUtil.logout();
        }
    }

    /** 强制下线指定账号在所有端上的全部会话（用于改密码、管理员禁用账号） */
    public static void logoutAccount(String role, Long userId) {
        if (role == null || userId == null) return;
        StpUtil.kickout(buildLoginId(role, userId));
    }

    /** 解析复合 loginId（格式 ROLE:userId） */
    public static Principal parseLoginId(Object loginIdObj) {
        if (loginIdObj == null) return null;
        String raw = String.valueOf(loginIdObj).trim();
        int idx = raw.indexOf(':');
        if (idx <= 0 || idx >= raw.length() - 1) return null;
        String role = raw.substring(0, idx).toUpperCase();
        try {
            Long userId = Long.parseLong(raw.substring(idx + 1));
            return new Principal(userId, role);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
