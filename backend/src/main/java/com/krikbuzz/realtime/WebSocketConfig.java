package com.krikbuzz.realtime;

import com.krikbuzz.common.AppProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final KrikbuzzWebSocketHandler handler;
    private final AppProperties properties;

    public WebSocketConfig(KrikbuzzWebSocketHandler handler, AppProperties properties) {
        this.handler = handler;
        this.properties = properties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] allowed = properties.allowedOriginList().isEmpty()
                ? new String[]{"*"}
                : properties.allowedOriginList().toArray(new String[0]);
        registry.addHandler(handler, "/ws")
                .setAllowedOriginPatterns(allowed);
    }
}
