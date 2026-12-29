package toptrumps.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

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
        registry.addHandler(handler, "/ws").addInterceptors(new HandshakeInterceptor() {
            @Override
            public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                           WebSocketHandler socketHandler, Map<String, Object> attributes) {
                String address = ClientAddress.of(((ServletServerHttpRequest) request).getServletRequest());
                boolean accepted = handler.accept(address, attributes);
                if (!accepted) {
                    response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                }
                return accepted;
            }

            @Override
            public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                       WebSocketHandler socketHandler, Exception exception) {
            }
        });
    }
}
