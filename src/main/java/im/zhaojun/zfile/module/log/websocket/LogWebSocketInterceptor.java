package im.zhaojun.zfile.module.log.websocket;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.module.user.service.AdminTokenVerifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * WebSocket 握手拦截器，用于管理员权限校验
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class LogWebSocketInterceptor implements HandshakeInterceptor {

    private static final String SEC_WEBSOCKET_PROTOCOL = "Sec-WebSocket-Protocol";

    private final AdminTokenVerifier adminTokenVerifier;

    private final ZFileProperties zFileProperties;

    public LogWebSocketInterceptor(AdminTokenVerifier adminTokenVerifier, ZFileProperties zFileProperties) {
        this.adminTokenVerifier = adminTokenVerifier;
        this.zFileProperties = zFileProperties;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        try {
            if (zFileProperties.isDemoSite()) {
                log.warn("演示站拒绝日志 WebSocket 握手");
                return false;
            }
            if (request instanceof ServletServerHttpRequest servletRequest) {
                String token = extractToken(servletRequest);
                AdminTokenVerifier.Result verification = token != null && !token.isEmpty()
                        ? adminTokenVerifier.verifyToken(token)
                        : adminTokenVerifier.verifyCurrentLogin();

                if (!verification.loggedIn()) {
                    log.warn("WebSocket 握手失败: 未登录");
                    return false;
                }

                if (!verification.admin()) {
                    log.warn("WebSocket 握手失败: 非管理员, userId={}", verification.loginId());
                    return false;
                }

                attributes.put("userId", verification.loginId());
                log.info("WebSocket 握手成功: userId={}", verification.loginId());
                return true;
            }

            log.warn("WebSocket 握手失败: 未登录");
            return false;
        } catch (Exception e) {
            log.error("WebSocket 握手异常", e);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
    }

    private String extractToken(ServletServerHttpRequest servletRequest) {
        String tokenProtocol = LogWebSocketHandshakeHandler.findTokenProtocol(
                servletRequest.getHeaders().get(SEC_WEBSOCKET_PROTOCOL));
        if (tokenProtocol != null) {
            return tokenProtocol.substring(LogWebSocketHandshakeHandler.TOKEN_PROTOCOL_PREFIX.length());
        }
        return servletRequest.getServletRequest().getParameter("token");
    }

}