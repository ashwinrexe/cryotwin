package io.cryotwin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocket
class WebConfig implements WebSocketConfigurer, WebMvcConfigurer {
    private final TelemetrySocket socket;
    private final String[] origins;

    WebConfig(TelemetrySocket socket, @Value("${cryotwin.cors-allowed-origins}") String origins) {
        this.socket = socket;
        this.origins = origins.trim().split("\\s*,\\s*");
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(socket, "/ws/telemetry").setAllowedOrigins(origins);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**").allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE");
    }
}
