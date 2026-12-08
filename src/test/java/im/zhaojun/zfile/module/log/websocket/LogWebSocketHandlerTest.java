package im.zhaojun.zfile.module.log.websocket;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link LogWebSocketHandler} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogWebSocketHandler 单元测试")
class LogWebSocketHandlerTest {

    @Mock
    private LogTailHub logTailHub;

    @Mock
    private WebSocketSession session;

    @Nested
    @DisplayName("connection")
    class ConnectionTest {

        @Test
        @DisplayName("未鉴权连接应被关闭")
        void afterConnectionEstablished_withoutUserId_shouldCloseSession() throws Exception {
            LogWebSocketHandler handler = new LogWebSocketHandler(logTailHub);
            when(session.getId()).thenReturn("session-1");
            when(session.getAttributes()).thenReturn(new HashMap<>());

            handler.afterConnectionEstablished(session);

            verify(session).close(CloseStatus.POLICY_VIOLATION);
        }

        @Test
        @DisplayName("已鉴权连接应保持打开")
        void afterConnectionEstablished_withUserId_shouldKeepSessionOpen() throws Exception {
            LogWebSocketHandler handler = new LogWebSocketHandler(logTailHub);
            Map<String, Object> attributes = new HashMap<>();
            attributes.put("userId", 1);
            when(session.getId()).thenReturn("session-1");
            when(session.getAttributes()).thenReturn(attributes);

            handler.afterConnectionEstablished(session);

            verify(session, never()).close(any(CloseStatus.class));
        }

    }

    @Nested
    @DisplayName("message")
    class MessageTest {

        @Test
        @DisplayName("订阅消息应委托 Hub 订阅指定日志文件")
        void handleTextMessage_subscribe_shouldDelegateToHub() throws Exception {
            LogWebSocketHandler handler = new LogWebSocketHandler(logTailHub);

            handler.handleMessage(session,
                    new TextMessage("{\"type\":\"SUBSCRIBE\",\"fileKey\":\"main\",\"tailLines\":50}"));

            verify(logTailHub).subscribe(session, "main", 50);
        }

        @Test
        @DisplayName("Ping 消息应回复 Pong")
        void handleTextMessage_ping_shouldSendPong() throws Exception {
            LogWebSocketHandler handler = new LogWebSocketHandler(logTailHub);

            handler.handleMessage(session, new TextMessage("{\"type\":\"PING\"}"));

            ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
            verify(session).sendMessage(messageCaptor.capture());
            assertTrue(messageCaptor.getValue().getPayload().contains("\"type\":\"PONG\""));
        }

        @Test
        @DisplayName("未知消息类型应返回错误消息")
        void handleTextMessage_unknownType_shouldSendErrorMessage() throws Exception {
            LogWebSocketHandler handler = new LogWebSocketHandler(logTailHub);

            handler.handleMessage(session, new TextMessage("{\"type\":\"UNKNOWN\"}"));

            ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
            verify(session).sendMessage(messageCaptor.capture());
            assertTrue(messageCaptor.getValue().getPayload().contains("\"type\":\"ERROR\""));
            assertTrue(messageCaptor.getValue().getPayload().contains("未知消息类型"));
        }

    }

}