package com.krikbuzz.realtime;

import com.krikbuzz.common.AppProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.ArrayList;
import java.util.List;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final KrikbuzzWebSocketHandler handler;
    private final AppProperties properties;
    private final Environment env;

    public WebSocketConfig(KrikbuzzWebSocketHandler handler, AppProperties properties, Environment env) {
        this.handler = handler;
        this.properties = properties;
        this.env = env;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        List<String> patterns = new ArrayList<>(properties.allowedOriginList());
        String renderUrl = env.getProperty("RENDER_EXTERNAL_URL");
        if (renderUrl != null && !renderUrl.isBlank()) {
            patterns.add(renderUrl.replaceAll("/+$", ""));
        }
        // In non-prod or when APP_ALLOWED_ORIGINS isn't explicitly locked, support single-origin hosts
        if (patterns.isEmpty() || !env.acceptsProfiles(Profiles.of("prod"))) {
            patterns.add("http://localhost:*");
            patterns.add("http://127.0.0.1:*");
            if (patterns.size() <= 2) {
                patterns.add("https://*.onrender.com");
            }
        }
        registry.addHandler(handler, "/ws")
                .setAllowedOriginPatterns(patterns.toArray(new String[0]));
    }
}
