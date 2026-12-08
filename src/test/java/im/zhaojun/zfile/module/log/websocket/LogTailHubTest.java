package im.zhaojun.zfile.module.log.websocket;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.log.model.LogContentResult;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LogTailReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link LogTailHub} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogTailHub 单元测试")
class LogTailHubTest {

    @Mock
    private LogFileService logFileService;

    @Mock
    private LogTailReader logTailReader;

    @Mock
    private WebSocketSession session;

    @Mock
    private WebSocketSession otherSession;

    private LogTailHub logTailHub;

    @AfterEach
    void tearDown() {
        if (logTailHub != null) {
            logTailHub.shutdown();
        }
    }

    @Nested
    @DisplayName("subscribe")
    class SubscribeTest {

        @Test
        @DisplayName("订阅日志文件应发送初始日志并登记订阅状态")
        void subscribe_validFile_shouldSendInitialLinesAndTrackSubscription() throws Exception {
            logTailHub = new LogTailHub(logFileService, logTailReader);
            Path logPath = Path.of("zfile.log");
            when(session.getId()).thenReturn("session-1");
            when(session.isOpen()).thenReturn(true);
            when(logFileService.resolve("main")).thenReturn(logPath);
            when(logTailReader.tailLines(logPath, 50)).thenReturn(logResult(List.of("line-1")));

            logTailHub.subscribe(session, "main", 50);

            ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
            verify(session).sendMessage(messageCaptor.capture());
            String payload = messageCaptor.getValue().getPayload();
            assertTrue(payload.contains("\"type\":\"LOG_BATCH\""));
            assertTrue(payload.contains("\"fileKey\":\"main\""));
            assertTrue(payload.contains("line-1"));
        }

        @Test
        @DisplayName("文件增长后应推送新增日志，订阅时末尾未写完的行补全后整行推送")
        void subscribe_fileGrows_shouldPushAppendedLinesFromInitialOffset(@TempDir Path tempDir) throws Exception {
            Path logPath = tempDir.resolve("zfile.log");
            Files.writeString(logPath, "one\ntwo-");
            logTailHub = new LogTailHub(logFileService, new LogTailReader());
            when(session.getId()).thenReturn("session-1");
            when(session.isOpen()).thenReturn(true);
            when(logFileService.resolve("main")).thenReturn(logPath);

            logTailHub.subscribe(session, "main", 50);
            Files.writeString(logPath, "done\n", StandardOpenOption.APPEND);

            ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
            verify(session, timeout(3000).times(2)).sendMessage(messageCaptor.capture());
            List<Object> batches = messageCaptor.getAllValues().stream()
                    .map(message -> JsonUtil.parseObject(message.getPayload(), Map.class).get("lines"))
                    .toList();
            assertEquals(List.of(List.of("one"), List.of("two-done")), batches);
        }

        @Test
        @DisplayName("订阅失败应向当前会话发送错误消息")
        void subscribe_resolveThrows_shouldSendErrorMessage() throws Exception {
            logTailHub = new LogTailHub(logFileService, logTailReader);
            when(session.getId()).thenReturn("session-1");
            when(session.isOpen()).thenReturn(true);
            when(logFileService.resolve("missing")).thenThrow(new IllegalArgumentException("文件不存在"));

            logTailHub.subscribe(session, "missing", 50);

            ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
            verify(session).sendMessage(messageCaptor.capture());
            String payload = messageCaptor.getValue().getPayload();
            assertTrue(payload.contains("\"type\":\"ERROR\""));
            assertTrue(payload.contains("订阅失败"));
            verifyNoInteractions(logTailReader);
        }

    }

    @Nested
    @DisplayName("unsubscribe")
    class UnsubscribeTest {

        @Test
        @DisplayName("取消最后一个订阅者后应停止轮询")
        void unsubscribe_lastSubscriber_shouldStopPolling() throws Exception {
            logTailHub = new LogTailHub(logFileService, logTailReader);
            Path logPath = Path.of("zfile.log");
            Path otherPath = Path.of("other.log");
            when(session.getId()).thenReturn("session-1");
            when(session.isOpen()).thenReturn(true);
            when(otherSession.getId()).thenReturn("session-2");
            when(otherSession.isOpen()).thenReturn(true);
            when(logFileService.resolve("main")).thenReturn(logPath);
            when(logFileService.resolve("other")).thenReturn(otherPath);
            when(logTailReader.tailLines(any(), eq(50))).thenReturn(logResult(List.of("line-1")));
            AtomicLong size = new AtomicLong(12L);
            AtomicInteger mainPolls = new AtomicInteger();
            when(logTailReader.getFileSize(logPath)).thenAnswer(invocation -> {
                mainPolls.incrementAndGet();
                return size.getAndAdd(10L);
            });
            when(logTailReader.readFromOffset(eq(logPath), anyLong(), anyInt())).thenReturn(logResult(List.of("more")));
            List<Integer> mainPollsAtOtherPoll = new CopyOnWriteArrayList<>();
            CountDownLatch otherPolls = new CountDownLatch(4);
            when(logTailReader.getFileSize(otherPath)).thenAnswer(invocation -> {
                mainPollsAtOtherPoll.add(mainPolls.get());
                otherPolls.countDown();
                return 0L;
            });
            logTailHub.subscribe(session, "main", 50);
            verify(session, timeout(3000).atLeast(2)).sendMessage(any(TextMessage.class));

            logTailHub.unsubscribe(session);
            // 另一文件的任务与主任务轮询周期相同；它第 2 到第 4 次轮询相隔两个周期，主任务未停止时其间必有轮询
            logTailHub.subscribe(otherSession, "other", 50);
            assertTrue(otherPolls.await(5, TimeUnit.SECONDS));

            assertEquals(mainPollsAtOtherPoll.get(1), mainPollsAtOtherPoll.get(3));
        }

    }

    private LogContentResult logResult(List<String> lines) {
        LogContentResult result = new LogContentResult();
        result.setLines(lines);
        result.setNextOffset(0L);
        return result;
    }

}