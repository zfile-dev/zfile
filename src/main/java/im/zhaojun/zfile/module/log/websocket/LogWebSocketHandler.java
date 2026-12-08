package im.zhaojun.zfile.module.log.websocket;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;

/**
 * 日志 WebSocket 处理器
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class LogWebSocketHandler extends TextWebSocketHandler {

    private final LogTailHub logTailHub;

    public LogWebSocketHandler(LogTailHub logTailHub) {
        this.logTailHub = logTailHub;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Object userId = session.getAttributes().get("userId");
        log.info("WebSocket 连接建立: sessionId={}, userId={}", session.getId(), userId);

        if (userId == null) {
            log.warn("WebSocket 连接建立但未鉴权: sessionId={}", session.getId());
            session.close(CloseStatus.POLICY_VIOLATION);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String payload = message.getPayload();
        log.debug("收到 WebSocket 消息: sessionId={}, payload={}", session.getId(), payload);

        try {
            ObjectNode msg = JsonUtil.parseObjectNode(payload);
            // 外部客户端原始输入, 解析为空时忽略该非法消息, 避免后续解引用 NPE 及异常断连
            if (msg == null) {
                log.debug("收到无法解析的 WebSocket 消息, 已忽略: sessionId={}, payload={}", session.getId(), payload);
                return;
            }
            String type = msg.get("type").asText();

            switch (type) {
                case "SUBSCRIBE" -> {
                    String fileKey = msg.get("fileKey").asText();
                    int tailLines = msg.has("tailLines") ? msg.get("tailLines").asInt() : 200;
                    logTailHub.subscribe(session, fileKey, tailLines);
                }
                case "UNSUBSCRIBE" -> logTailHub.unsubscribe(session);
                case "PING" -> {
                    String pongMsg = JsonUtil.toJson(Map.of("type", "PONG"));
                    session.sendMessage(new TextMessage(pongMsg));
                }
                default -> {
                    String errorMsg = JsonUtil.toJson(Map.of(
                            "type", "ERROR",
                            "message", "未知消息类型: " + type
                    ));
                    session.sendMessage(new TextMessage(errorMsg));
                }
            }
        } catch (Exception e) {
            log.error("处理 WebSocket 消息失败", e);
            String errorMsg = JsonUtil.toJson(Map.of(
                    "type", "ERROR",
                    "message", "消息处理失败: " + e.getMessage()
            ));
            session.sendMessage(new TextMessage(errorMsg));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        log.info("WebSocket 连接关闭: sessionId={}, status={}", session.getId(), status);
        logTailHub.unsubscribe(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        log.error("WebSocket 传输错误: sessionId={}", session.getId(), exception);
        logTailHub.unsubscribe(session);
    }

}