package toptrumps.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** By default Spring only accepts WebSockets opened by pages from this same site. */
@Configuration
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final LobbySocketHandler handler;

    WebSocketConfig(LobbySocketHandler handler) {
        this.handler = handler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws");
    }
}
