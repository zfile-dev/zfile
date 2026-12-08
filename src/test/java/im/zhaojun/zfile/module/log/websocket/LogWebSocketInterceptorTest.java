package im.zhaojun.zfile.module.log.websocket;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.module.user.service.AdminTokenVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link LogWebSocketInterceptor} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogWebSocketInterceptor 单元测试")
class LogWebSocketInterceptorTest {

    @Mock
    private AdminTokenVerifier adminTokenVerifier;

    @Mock
    private ServerHttpResponse response;

    @Mock
    private WebSocketHandler webSocketHandler;

    private final ZFileProperties zFileProperties = new ZFileProperties();

    @Nested
    @DisplayName("beforeHandshake")
    class BeforeHandshakeTest {

        @Test
        @DisplayName("子协议携带 token 且用户为管理员时应放行并写入用户 ID")
        void beforeHandshake_tokenProtocolAdmin_shouldAllow() {
            LogWebSocketInterceptor interceptor = new LogWebSocketInterceptor(adminTokenVerifier, zFileProperties);
            MockHttpServletRequest servletRequest = new MockHttpServletRequest();
            servletRequest.addHeader("Sec-WebSocket-Protocol", "chat, zfile-token.token-1");
            Map<String, Object> attributes = new HashMap<>();
            when(adminTokenVerifier.verifyToken("token-1")).thenReturn(new AdminTokenVerifier.Result(1, true));

            boolean result = interceptor.beforeHandshake(new ServletServerHttpRequest(servletRequest),
                    response, webSocketHandler, attributes);

            assertTrue(result);
            assertEquals(1, attributes.get("userId"));
        }

        @Test
        @DisplayName("无 token 时按当前会话登录态校验并写入用户 ID")
        void beforeHandshake_currentLoginAdmin_shouldAllow() {
            LogWebSocketInterceptor interceptor = new LogWebSocketInterceptor(adminTokenVerifier, zFileProperties);
            Map<String, Object> attributes = new HashMap<>();
            when(adminTokenVerifier.verifyCurrentLogin()).thenReturn(new AdminTokenVerifier.Result("2", true));

            boolean result = interceptor.beforeHandshake(new ServletServerHttpRequest(new MockHttpServletRequest()),
                    response, webSocketHandler, attributes);

            assertTrue(result);
            assertEquals("2", attributes.get("userId"));
        }

        @Test
        @DisplayName("未登录时应拒绝握手")
        void beforeHandshake_notLogin_shouldReject() {
            LogWebSocketInterceptor interceptor = new LogWebSocketInterceptor(adminTokenVerifier, zFileProperties);
            Map<String, Object> attributes = new HashMap<>();
            when(adminTokenVerifier.verifyCurrentLogin()).thenReturn(new AdminTokenVerifier.Result(null, false));

            boolean result = interceptor.beforeHandshake(new ServletServerHttpRequest(new MockHttpServletRequest()),
                    response, webSocketHandler, attributes);

            assertFalse(result);
            assertTrue(attributes.isEmpty());
        }

        @Test
        @DisplayName("非管理员应拒绝握手")
        void beforeHandshake_notAdmin_shouldReject() {
            LogWebSocketInterceptor interceptor = new LogWebSocketInterceptor(adminTokenVerifier, zFileProperties);
            MockHttpServletRequest servletRequest = new MockHttpServletRequest();
            servletRequest.setParameter("token", "token-2");
            Map<String, Object> attributes = new HashMap<>();
            when(adminTokenVerifier.verifyToken("token-2")).thenReturn(new AdminTokenVerifier.Result(3, false));

            boolean result = interceptor.beforeHandshake(new ServletServerHttpRequest(servletRequest),
                    response, webSocketHandler, attributes);

            assertFalse(result);
            assertTrue(attributes.isEmpty());
        }

        @Test
        @DisplayName("演示站拒绝日志 WebSocket 握手")
        void beforeHandshake_demoSite_shouldReject() {
            zFileProperties.setDemoSite(true);
            LogWebSocketInterceptor interceptor = new LogWebSocketInterceptor(
                    adminTokenVerifier, zFileProperties);

            boolean result = interceptor.beforeHandshake(
                    new ServletServerHttpRequest(new MockHttpServletRequest()),
                    response, webSocketHandler, new HashMap<>());

            assertFalse(result);
            verifyNoInteractions(adminTokenVerifier);
        }

    }

}