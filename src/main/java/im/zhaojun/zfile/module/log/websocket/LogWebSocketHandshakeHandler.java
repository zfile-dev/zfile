package im.zhaojun.zfile.module.log.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import java.util.List;

/**
 * 回写客户端提交的 token 子协议；浏览器要求握手响应中的协议值与请求完全一致。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class LogWebSocketHandshakeHandler extends DefaultHandshakeHandler {

    /**
     * 携带登录 token 的子协议前缀，完整子协议为前缀加 token。
     */
    static final String TOKEN_PROTOCOL_PREFIX = "zfile-token.";

    @Override
    @Nullable
    protected String selectProtocol(List<String> requestedProtocols, WebSocketHandler webSocketHandler) {
        String selectedProtocol = findTokenProtocol(requestedProtocols);
        if (selectedProtocol != null) {
            // 注意：子协议中包含 token，不能输出到日志
            log.debug("WebSocket 子协议协商成功: 使用 token 子协议");
            return selectedProtocol;
        }
        return super.selectProtocol(requestedProtocols, webSocketHandler);
    }

    /**
     * 在 Sec-WebSocket-Protocol 请求头的取值中查找 token 子协议，单个取值可能是逗号分隔的协议列表。
     *
     * @param   protocolValues
     *          请求头取值，可为 null
     * @return  首个 token 子协议（含前缀），没有时返回 null
     */
    @Nullable
    static String findTokenProtocol(@Nullable List<String> protocolValues) {
        if (protocolValues == null) {
            return null;
        }
        for (String protocolValue : protocolValues) {
            if (protocolValue == null || protocolValue.isEmpty()) {
                continue;
            }
            for (String protocol : protocolValue.split(",")) {
                String trimmedProtocol = protocol.trim();
                if (trimmedProtocol.startsWith(TOKEN_PROTOCOL_PREFIX)) {
                    return trimmedProtocol;
                }
            }
        }
        return null;
    }

}