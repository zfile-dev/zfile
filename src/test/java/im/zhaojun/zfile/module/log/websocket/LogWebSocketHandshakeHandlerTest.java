package im.zhaojun.zfile.module.log.websocket;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link LogWebSocketHandshakeHandler} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("LogWebSocketHandshakeHandler 单元测试")
class LogWebSocketHandshakeHandlerTest {

    @Nested
    @DisplayName("selectProtocol")
    class SelectProtocolTest {

        @Test
        @DisplayName("请求子协议包含 token 协议时应原样回写")
        void selectProtocol_tokenProtocol_shouldReturnTokenProtocol() {
            LogWebSocketHandshakeHandler handler = new LogWebSocketHandshakeHandler();

            String result = handler.selectProtocol(List.of("json, zfile-token.abc123"), null);

            assertEquals("zfile-token.abc123", result);
        }

        @Test
        @DisplayName("请求子协议不包含 token 协议时应交由默认逻辑")
        void selectProtocol_withoutTokenProtocol_shouldReturnNull() {
            LogWebSocketHandshakeHandler handler = new LogWebSocketHandshakeHandler();

            String result = handler.selectProtocol(List.of("json"), null);

            assertNull(result);
        }

    }

}