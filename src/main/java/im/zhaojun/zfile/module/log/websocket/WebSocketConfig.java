package im.zhaojun.zfile.module.log.websocket;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 配置类
 *
 * @author zhaojun
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final LogWebSocketHandler logWebSocketHandler;

    private final LogWebSocketHandshakeHandler logWebSocketHandshakeHandler;

    private final LogWebSocketInterceptor logWebSocketInterceptor;

    public WebSocketConfig(LogWebSocketHandler logWebSocketHandler,
                           LogWebSocketHandshakeHandler logWebSocketHandshakeHandler,
                           LogWebSocketInterceptor logWebSocketInterceptor) {
        this.logWebSocketHandler = logWebSocketHandler;
        this.logWebSocketHandshakeHandler = logWebSocketHandshakeHandler;
        this.logWebSocketInterceptor = logWebSocketInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(logWebSocketHandler, "/api/admin/log/ws")
                .addInterceptors(logWebSocketInterceptor)
                .setHandshakeHandler(logWebSocketHandshakeHandler)
                .setAllowedOriginPatterns("*");
    }

}