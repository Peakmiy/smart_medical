package com.example.smart_medical_system.config;

import com.example.smart_medical_system.websocket.ConsultationWebSocketHandler;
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

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(consultationHandler, "/ws/consultation/{consultationId}")
                .addInterceptors(authInterceptor).setAllowedOrigins("*");
    }
}
