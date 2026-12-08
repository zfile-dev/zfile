package im.zhaojun.zfile.module.log.websocket;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.log.model.LogContentResult;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LogTailReader;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 日志流推送中心，管理 WebSocket 会话与日志文件的订阅关系
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class LogTailHub {

    private final LogFileService logFileService;

    private final LogTailReader logTailReader;

    private final Map<String, TailTask> tasks = new ConcurrentHashMap<>();

    private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    private static final int POLL_INTERVAL_MS = 500;

    private static final int MAX_LINES_PER_BATCH = 100;

    public LogTailHub(LogFileService logFileService, LogTailReader logTailReader) {
        this.logFileService = logFileService;
        this.logTailReader = logTailReader;
    }

    /**
     * 订阅日志文件
     *
     * @param   session
     *          WebSocket 会话
     *
     * @param   fileKey
     *          日志文件标识
     *
     * @param   tailLines
     *          初始显示行数
     */
    public void subscribe(WebSocketSession session, String fileKey, int tailLines) {
        String sessionId = session.getId();
        log.info("订阅日志文件: sessionId={}, fileKey={}, tailLines={}", sessionId, fileKey, tailLines);

        unsubscribe(session);

        try {
            Path path = logFileService.resolve(fileKey);

            LogContentResult initial = logTailReader.tailLines(path, tailLines);
            sendMessage(session, createLogBatchMessage(fileKey, initial.getLines()));

            Subscription sub = new Subscription(session, fileKey);
            subscriptions.put(sessionId, sub);

            tasks.computeIfAbsent(fileKey, key -> startTailTask(key, path, initial.getNextOffset()));

        } catch (Exception e) {
            log.error("订阅日志文件失败", e);
            sendMessage(session, createErrorMessage("订阅失败: " + e.getMessage()));
        }
    }

    /**
     * 取消订阅
     *
     * @param   session
     *          WebSocket 会话
     */
    public void unsubscribe(WebSocketSession session) {
        String sessionId = session.getId();
        Subscription sub = subscriptions.remove(sessionId);
        if (sub != null) {
            log.info("取消订阅: sessionId={}, fileKey={}", sessionId, sub.fileKey);
            maybeStopTask(sub.fileKey);
        }
    }

    /**
     * 启动 tail 任务，从 startOffset 续读。startOffset 取初次读取返回的 nextOffset：初次读取不返回末尾未写完的行，
     * 从文件末尾续读会丢掉该行已写出的部分。
     */
    private TailTask startTailTask(String fileKey, Path path, long startOffset) {
        TailTask task = new TailTask(fileKey, path, startOffset);
        task.future = scheduler.scheduleWithFixedDelay(task::poll, 0, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
        log.info("启动 tail 任务: fileKey={}", fileKey);
        return task;
    }

    /**
     * 如果没有订阅者则停止任务
     */
    private void maybeStopTask(String fileKey) {
        boolean hasSubscribers = subscriptions.values().stream()
                .anyMatch(sub -> sub.fileKey.equals(fileKey));
        if (!hasSubscribers) {
            TailTask task = tasks.remove(fileKey);
            if (task != null) {
                task.stop();
                log.info("停止 tail 任务: fileKey={}", fileKey);
            }
        }
    }

    /**
     * 广播日志内容给订阅者
     */
    private void broadcast(String fileKey, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }

        String message = createLogBatchMessage(fileKey, lines);
        subscriptions.values().stream()
                .filter(sub -> sub.fileKey.equals(fileKey))
                .forEach(sub -> {
                    try {
                        if (sub.session.isOpen()) {
                            sendMessage(sub.session, message);
                        }
                    } catch (Exception e) {
                        log.warn("发送日志消息失败: sessionId={}", sub.session.getId(), e);
                    }
                });
    }

    private void sendMessage(WebSocketSession session, String message) {
        try {
            if (session.isOpen()) {
                synchronized (session) {
                    session.sendMessage(new TextMessage(message));
                }
            }
        } catch (IOException e) {
            log.warn("发送 WebSocket 消息失败: sessionId={}", session.getId(), e);
        }
    }

    private String createLogBatchMessage(String fileKey, List<String> lines) {
        return JsonUtil.toJson(Map.of(
                "type", "LOG_BATCH",
                "fileKey", fileKey,
                "lines", lines
        ));
    }

    private String createErrorMessage(String message) {
        return JsonUtil.toJson(Map.of(
                "type", "ERROR",
                "message", message
        ));
    }

    @PreDestroy
    public void shutdown() {
        tasks.values().forEach(TailTask::stop);
        scheduler.shutdownNow();
    }

    /**
     * 订阅信息
     */
    private static class Subscription {

        final WebSocketSession session;

        final String fileKey;

        Subscription(WebSocketSession session, String fileKey) {
            this.session = session;
            this.fileKey = fileKey;
        }

    }

    /**
     * Tail 任务
     */
    private class TailTask {

        final String fileKey;

        final Path path;

        volatile long lastOffset;

        ScheduledFuture<?> future;

        TailTask(String fileKey, Path path, long startOffset) {
            this.fileKey = fileKey;
            this.path = path;
            this.lastOffset = startOffset;
        }

        void poll() {
            try {
                long currentSize = logTailReader.getFileSize(path);

                // 文件被截断/轮转
                if (currentSize < lastOffset) {
                    log.info("检测到日志轮转: fileKey={}", fileKey);
                    lastOffset = 0;
                    broadcast(fileKey, List.of("[日志文件已轮转]"));
                }

                // 有新内容
                if (currentSize > lastOffset) {
                    LogContentResult result = logTailReader.readFromOffset(path, lastOffset, MAX_LINES_PER_BATCH);
                    lastOffset = result.getNextOffset();
                    broadcast(fileKey, result.getLines());
                }

            } catch (Exception e) {
                log.error("tail 任务执行失败: fileKey={}", fileKey, e);
            }
        }

        void stop() {
            if (future != null) {
                future.cancel(false);
            }
        }

    }

}