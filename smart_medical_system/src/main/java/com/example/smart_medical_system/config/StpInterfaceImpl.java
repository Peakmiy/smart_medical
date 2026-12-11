package com.example.smart_medical_system.config;

import cn.dev33.satoken.stp.StpInterface;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * Sa-Token 角色权限数据源：直接从复合 loginId（ROLE:userId）解析角色，零额外查库。
 */
@Component
public class StpInterfaceImpl implements StpInterface {

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return Collections.emptyList();
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        AuthContext.Principal principal = AuthContext.parseLoginId(loginId);
        if (principal == null) {
            return Collections.emptyList();
        }
        return List.of(principal.role());
    }
}
