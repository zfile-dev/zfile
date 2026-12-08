package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.user.service.AdminTokenVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("系统监控 SSE 推送")
class SystemMonitorStreamServiceTest {

    private final SystemMonitorService monitorService = mock(SystemMonitorService.class);

    private final AdminTokenVerifier adminTokenVerifier = mock(AdminTokenVerifier.class);

    private final ExecutorService executor = mock(ExecutorService.class);

    private final AtomicLong clock = new AtomicLong();

    private final List<CapturingEmitter> emitters = new ArrayList<>();

    private final SystemMonitorStreamService service = new SystemMonitorStreamService(
            monitorService, adminTokenVerifier, clock::get, executor, () -> {
                CapturingEmitter emitter = new CapturingEmitter();
                emitters.add(emitter);
                return emitter;
            });

    SystemMonitorStreamServiceTest() {
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(executor).execute(any(Runnable.class));
        when(monitorService.getMonitorInfo()).thenReturn(result(1000, 2000));
        when(adminTokenVerifier.verifyToken(any())).thenReturn(new AdminTokenVerifier.Result(1, true));
    }

    @Test
    @DisplayName("首次发送完整快照，十秒后只发送新增趋势点")
    void snapshotThenIncrementalAtPageInterval() {
        service.subscribe("token", 10, true);
        CapturingEmitter emitter = emitters.getFirst();
        assertEquals(List.of("snapshot"), emitter.names);
        assertEquals(List.of(1000L, 2000L), trendTimes(emitter.payloads.getFirst()));

        when(monitorService.getMonitorInfo()).thenReturn(result(1000, 2000, 3000, 4000));
        clock.set(9000);
        service.publish();
        assertEquals(1, emitter.payloads.size());
        clock.set(10000);
        service.publish();
        assertEquals(List.of("snapshot", "metrics"), emitter.names);
        assertEquals(List.of(3000L, 4000L), trendTimes(emitter.payloads.get(1)));

        clock.set(20000);
        service.publish();
        assertEquals(List.of(), trendTimes(emitter.payloads.get(2)));
    }

    @Test
    @DisplayName("后续连接只发送当前指标，不重发已有历史")
    void subsequentConnectionStartsWithCurrentMetrics() {
        service.subscribe("token", 30, false);
        CapturingEmitter emitter = emitters.getFirst();
        assertEquals(List.of("metrics"), emitter.names);
        assertEquals(List.of(), trendTimes(emitter.payloads.getFirst()));

        clock.set(15000);
        service.publish();
        assertEquals("heartbeat", emitter.names.getLast());
        verify(monitorService, times(1)).getMonitorInfo();

        when(monitorService.getMonitorInfo()).thenReturn(result(1000, 2000, 3000));
        clock.set(30000);
        service.publish();
        assertEquals(List.of(3000L), trendTimes(emitter.payloads.getLast()));
    }

    @Test
    @DisplayName("增量指标携带采样停止状态")
    void incrementalMetricsCarrySamplingStopped() {
        service.subscribe("token", 10, false);
        SystemMonitorResult stopped = result(1000, 2000);
        stopped.setSamplingStopped(true);
        when(monitorService.getMonitorInfo()).thenReturn(stopped);

        clock.set(10000);
        service.publish();

        assertTrue(((SystemMonitorResult) emitters.getFirst().payloads.getLast()).isSamplingStopped());
    }

    @Test
    @DisplayName("同一批到期订阅共用一次监控查询")
    void dueSubscribersShareOneRead() {
        service.subscribe("first", 5, true);
        service.subscribe("second", 10, true);
        clearInvocations(monitorService);

        clock.set(10000);
        service.publish();

        verify(monitorService, times(1)).getMonitorInfo();
        assertEquals(2, emitters.get(0).payloads.size());
        assertEquals(2, emitters.get(1).payloads.size());
    }

    @Test
    @DisplayName("登录或管理员权限失效时发送错误并关闭订阅")
    void expiredAuthorizationStopsSubscription() {
        Map<Integer, AdminTokenVerifier.Result> verifications = Map.of(
                401, new AdminTokenVerifier.Result(null, false),
                403, new AdminTokenVerifier.Result(1, false));
        for (int status : List.of(401, 403)) {
            when(adminTokenVerifier.verifyToken("token-" + status)).thenReturn(verifications.get(status));
            service.subscribe("token-" + status, 10, true);
            CapturingEmitter emitter = emitters.getLast();
            clock.addAndGet(10000);
            service.publish();
            assertEquals("error", emitter.names.getLast());
            assertEquals(status, ((Map<?, ?>) emitter.payloads.getLast()).get("status"));
            assertTrue(emitter.completed);
        }
        clearInvocations(monitorService);
        clock.addAndGet(60000);
        service.publish();
        verifyNoInteractions(monitorService);
    }

    @Test
    @DisplayName("关闭连接后不再查询或推送")
    void completionRemovesSubscription() {
        service.subscribe("token", 10, true);
        emitters.getFirst().completion.run();
        clearInvocations(monitorService);
        clock.set(10000);
        service.publish();
        verifyNoInteractions(monitorService);
    }

    @Test
    @DisplayName("慢客户端最多存在一个待发送任务")
    void slowSubscriberDoesNotAccumulateTasks() {
        doNothing().when(executor).execute(any(Runnable.class));
        service.subscribe("token", 5, true);
        clock.set(5000);
        service.publish();
        clock.set(10000);
        service.publish();
        verify(executor, times(1)).execute(any(Runnable.class));
    }

    @Test
    @DisplayName("发送队列满时释放订阅")
    void rejectedSendClosesSubscription() {
        doThrow(new RejectedExecutionException()).when(executor).execute(any(Runnable.class));
        service.subscribe("token", 5, true);
        clock.set(5000);
        service.publish();
        assertTrue(emitters.getFirst().completed);
        clearInvocations(monitorService);
        clock.set(10000);
        service.publish();
        verifyNoInteractions(monitorService);
    }

    @Test
    @DisplayName("显式无效的刷新间隔报错")
    void invalidIntervalFailsBeforeReadingMetrics() {
        for (int interval : List.of(0, -1, 1, 20, 61)) {
            assertThrows(BizException.class, () -> service.subscribe("token", interval, true));
        }
        verifyNoInteractions(monitorService);
    }

    private static SystemMonitorResult result(long... timestamps) {
        SystemMonitorResult result = new SystemMonitorResult();
        List<MonitorTrendPoint> points = new ArrayList<>();
        for (long timestamp : timestamps) {
            MonitorTrendPoint point = new MonitorTrendPoint();
            point.setTime(timestamp);
            points.add(point);
        }
        result.setTrend(points);
        return result;
    }

    private static List<Long> trendTimes(Object payload) {
        return ((SystemMonitorResult) payload).getTrend().stream().map(MonitorTrendPoint::getTime).toList();
    }

    private static final class CapturingEmitter extends SseEmitter {

        private final List<String> names = new ArrayList<>();

        private final List<Object> payloads = new ArrayList<>();

        private Runnable completion;

        private boolean completed;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            builder.build().forEach(item -> {
                if (item.getData() instanceof String text) {
                    if (text.startsWith("event:")) {
                        names.add(text.substring(6, text.indexOf('\n')));
                    }
                } else {
                    payloads.add(item.getData());
                }
            });
        }

        @Override
        public void onCompletion(Runnable callback) {
            completion = callback;
        }

        @Override
        public void complete() {
            completed = true;
        }

    }

}