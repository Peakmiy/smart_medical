package com.example.smart_medical_system.config;

import com.example.smart_medical_system.websocket.ConsultationWebSocketHandler;
import com.example.smart_medical_system.websocket.NotificationWebSocketAuthInterceptor;
import com.example.smart_medical_system.websocket.NotificationWebSocketHandler;
import com.example.smart_medical_system.websocket.WebSocketAuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {
    private final ConsultationWebSocketHandler consultationHandler;
    private final WebSocketAuthInterceptor authInterceptor;
    private final NotificationWebSocketHandler notificationHandler;
    private final NotificationWebSocketAuthInterceptor notificationAuthInterceptor;
    private final AppCorsProperties appCorsProperties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] allowedOrigins = appCorsProperties.getEffectiveAllowedOriginPatterns().toArray(String[]::new);
        registry.addHandler(consultationHandler, "/ws/consultation/{consultationId}")
                .addInterceptors(authInterceptor)
                .setAllowedOriginPatterns(allowedOrigins);
        registry.addHandler(notificationHandler, "/ws/notifications")
                .addInterceptors(notificationAuthInterceptor)
                .setAllowedOriginPatterns(allowedOrigins);
    }
}
