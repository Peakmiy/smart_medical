package com.example.smart_medical_system.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaHttpMethod;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

@Configuration
@RequiredArgsConstructor
public class SaTokenConfig implements WebMvcConfigurer {

    private final InternalAiAuthInterceptor internalAiAuthInterceptor;
    private final AppCorsProperties appCorsProperties;
    private final UploadProperties uploadProperties;

    /** 保留 BCryptPasswordEncoder，完全兼容数据库中已有的密码哈希 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 最高优先级 CORS 过滤器，确保预检请求及 401/403 响应均携带跨域响应头 */
    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(appCorsProperties.getEffectiveAllowedOriginPatterns());
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        FilterRegistrationBean<CorsFilter> bean = new FilterRegistrationBean<>(new CorsFilter(source));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    /** Sa-Token 路由级鉴权拦截器 + 内部 AI 工具接口鉴权拦截器 */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(internalAiAuthInterceptor)
                .addPathPatterns("/api/internal/ai/**");

        SaInterceptor saInterceptor = new SaInterceptor(handle -> {
            SaRouter.match(SaHttpMethod.OPTIONS).stop();

            SaRouter.match("/api/admin/**")
                    .check(r -> StpUtil.checkRole(AuthContext.ROLE_ADMIN))
                    .stop();
            SaRouter.match("/api/doctor/**")
                    .check(r -> StpUtil.checkRole(AuthContext.ROLE_DOCTOR))
                    .stop();
            SaRouter.match("/api/patient/**")
                    .check(r -> StpUtil.checkRole(AuthContext.ROLE_PATIENT))
                    .stop();
            SaRouter.match("/api/ai/**")
                    .check(r -> StpUtil.checkRole(AuthContext.ROLE_PATIENT))
                    .stop();
            // 患者专属预约、问诊与处方结算/退费接口，防止跨角色 ID 碰撞越权
            SaRouter.match(
                    "/api/appointments",
                    "/api/appointments/*/pay",
                    "/api/appointments/*/cancel",
                    "/api/consultations",
                    "/api/prescriptions/*/pay",
                    "/api/prescriptions/*/refund"
            ).check(r -> StpUtil.checkRole(AuthContext.ROLE_PATIENT))
                    .stop();
            SaRouter.match(
                    "/api/appointments/**",
                    "/api/consultations/**",
                    "/api/medical-records/**",
                    "/api/prescriptions/**",
                    "/api/files/consultation-image"
            ).check(r -> StpUtil.checkRoleOr(AuthContext.ROLE_PATIENT, AuthContext.ROLE_DOCTOR))
                    .stop();

            // 其余 /api/**（含 /api/auth/logout）只需已登录
            SaRouter.match("/api/**").check(r -> StpUtil.checkLogin());
        });

        // 跳过 Servlet 异步完成/超时阶段的二次 ASYNC 分发鉴权，避免 SSE 响应已提交后误触发异常
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                        if (request.getDispatcherType() == DispatcherType.ASYNC) {
                            return true;
                        }
                        return saInterceptor.preHandle(request, response, handler);
                    }
                })
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/patient/register",
                        "/api/patient/login",
                        "/api/patient/login-by-code",
                        "/api/patient/send-code",
                        "/api/patient/reset-password",
                        "/api/doctor/login",
                        "/api/admin/login",
                        "/api/departments",
                        "/api/departments/**",
                        "/api/doctors/**",
                        "/api/schedules/**",
                        "/api/appointments/config",
                        "/api/internal/ai/**"
                );
    }

    /** 映射本地上传的静态资源（如头像图片 /uploads/**） */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String prefix = uploadProperties.getNormalizedUrlPrefix();
        String location = uploadProperties.resolveBasePath().toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler(prefix + "/**")
                .addResourceLocations(location);
    }
}
