package com.example.smart_medical_system.config;

import com.example.smart_medical_system.common.BusinessException;
import com.example.smart_medical_system.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 内部 AI 工具查询接口鉴权拦截器。
 * 仅允许携带有效 X-Internal-Token 的 Python Agent 服务访问 /api/internal/ai/**。
 */
@Component
@RequiredArgsConstructor
public class InternalAiAuthInterceptor implements HandlerInterceptor {

    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";

    private final LlmConfig llmConfig;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String expected = llmConfig.getAgent().getInternalToken();
        String actual = request.getHeader(HEADER_INTERNAL_TOKEN);
        if (expected == null || expected.isBlank() || actual == null || actual.isBlank()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "缺少内部服务鉴权凭证");
        }
        boolean matched = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
        if (!matched) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "内部服务鉴权失败");
        }
        return true;
    }
}
