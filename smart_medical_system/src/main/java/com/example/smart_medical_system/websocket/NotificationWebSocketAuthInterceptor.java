package com.example.smart_medical_system.websocket;

import cn.dev33.satoken.stp.StpUtil;
import com.example.smart_medical_system.config.AuthContext;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 医患全局实时通知 WebSocket 握手鉴权拦截器（/ws/notifications?token=...）。
 * 基于 Sa-Token 解析并绑定当前用户身份（ROLE:userId），按角色隔离推送目标。
 */
@Component
public class NotificationWebSocketAuthInterceptor implements HandshakeInterceptor {

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String token = extractToken(request.getURI().getQuery());
        if (token == null || token.isBlank()) {
            return false;
        }
        Object loginId = StpUtil.getLoginIdByToken(token);
        AuthContext.Principal principal = AuthContext.parseLoginId(loginId);
        if (principal == null) {
            return false;
        }
        long activeTimeout = StpUtil.getStpLogic().getTokenActiveTimeoutByToken(token);
        if (activeTimeout == -2L) {
            return false;
        }

        attributes.put("userId", principal.userId());
        attributes.put("role", principal.role());
        attributes.put("userKey", AuthContext.buildLoginId(principal.role(), principal.userId()));
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception ex) {
    }

    private String extractToken(String query) {
        if (query == null || query.isBlank()) return null;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = pair.substring(0, eq);
            if ("token".equals(key)) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8).trim();
                } catch (IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
