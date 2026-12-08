package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.user.service.AdminTokenVerifier;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

@Slf4j
@Service
public class SystemMonitorStreamService {

    private static final long HEARTBEAT_INTERVAL_MILLIS = 15_000;

    private final SystemMonitorService systemMonitorService;

    private final AdminTokenVerifier adminTokenVerifier;

    private final LongSupplier clock;

    private final ExecutorService sendExecutor;

    private final Supplier<SseEmitter> emitterFactory;

    private final Set<Subscription> subscriptions = ConcurrentHashMap.newKeySet();

    @Autowired
    public SystemMonitorStreamService(SystemMonitorService systemMonitorService, AdminTokenVerifier adminTokenVerifier) {
        this(systemMonitorService, adminTokenVerifier, System::currentTimeMillis,
                new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), runnable -> {
                    Thread thread = new Thread(runnable, "monitor-stream-send");
                    thread.setDaemon(true);
                    return thread;
                }), () -> new SseEmitter(0L));
    }

    SystemMonitorStreamService(SystemMonitorService systemMonitorService, AdminTokenVerifier adminTokenVerifier,
                               LongSupplier clock, ExecutorService sendExecutor, Supplier<SseEmitter> emitterFactory) {
        this.systemMonitorService = systemMonitorService;
        this.adminTokenVerifier = adminTokenVerifier;
        this.clock = clock;
        this.sendExecutor = sendExecutor;
        this.emitterFactory = emitterFactory;
    }

    public SseEmitter subscribe(String token, int interval, boolean snapshot) {
        if (!List.of(5, 10, 30, 60).contains(interval)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的监控刷新间隔: " + interval);
        }
        SystemMonitorResult initial = systemMonitorService.getMonitorInfo();
        long now = clock.getAsLong();
        Subscription subscription = new Subscription(emitterFactory.get(), token, interval * 1000L, now);
        subscription.lastTrendTime = latestTrendTime(initial);
        subscription.emitter.onCompletion(() -> subscriptions.remove(subscription));
        subscription.emitter.onTimeout(() -> close(subscription));
        subscription.emitter.onError(error -> subscriptions.remove(subscription));
        try {
            subscription.emitter.send(SseEmitter.event().name(snapshot ? "snapshot" : "metrics")
                    .data(snapshot ? initial : incremental(initial, subscription.lastTrendTime), MediaType.APPLICATION_JSON));
        } catch (IOException exception) {
            throw new IllegalStateException("发送监控初始数据失败", exception);
        }
        subscriptions.add(subscription);
        return subscription.emitter;
    }

    @Scheduled(fixedDelay = 1000)
    public void publish() {
        long now = clock.getAsLong();
        SystemMonitorResult current = null;
        for (Subscription subscription : subscriptions) {
            boolean metricsDue = now >= subscription.nextMetricsAt;
            if ((!metricsDue && now - subscription.lastSentAt < HEARTBEAT_INTERVAL_MILLIS)
                    || !subscription.sending.compareAndSet(false, true)) {
                continue;
            }
            try {
                if (metricsDue && current == null) {
                    current = systemMonitorService.getMonitorInfo();
                }
                SystemMonitorResult data = metricsDue ? current : null;
                sendExecutor.execute(() -> send(subscription, data, now));
            } catch (RejectedExecutionException exception) {
                subscription.sending.set(false);
                close(subscription);
            } catch (Exception exception) {
                subscription.sending.set(false);
                log.warn("生成监控推送数据失败", exception);
                close(subscription);
            }
        }
    }

    private void send(Subscription subscription, SystemMonitorResult current, long now) {
        try {
            if (!subscriptions.contains(subscription)) {
                return;
            }
            int status = authorizationStatus(subscription.token);
            if (status != 200) {
                subscription.emitter.send(SseEmitter.event().name("error").data(Map.of(
                        "status", status, "message", status == 401 ? "登录已失效，请重新登录" : "管理员权限已失效")));
                close(subscription);
                return;
            }
            if (current == null) {
                subscription.emitter.send(SseEmitter.event().name("heartbeat").data(now));
            } else {
                subscription.emitter.send(SseEmitter.event().name("metrics")
                        .data(incremental(current, subscription.lastTrendTime), MediaType.APPLICATION_JSON));
                subscription.lastTrendTime = latestTrendTime(current);
                subscription.nextMetricsAt = now + subscription.intervalMillis;
            }
            subscription.lastSentAt = now;
        } catch (IOException exception) {
            subscriptions.remove(subscription);
        } catch (Exception exception) {
            log.warn("发送监控推送数据失败", exception);
            close(subscription);
        } finally {
            subscription.sending.set(false);
        }
    }

    private int authorizationStatus(String token) {
        AdminTokenVerifier.Result verification = adminTokenVerifier.verifyToken(token);
        if (!verification.loggedIn()) {
            return 401;
        }
        return verification.admin() ? 200 : 403;
    }

    private SystemMonitorResult incremental(SystemMonitorResult current, long lastTrendTime) {
        SystemMonitorResult result = new SystemMonitorResult();
        result.setSystem(current.getSystem());
        result.setProcess(current.getProcess());
        result.setNetwork(current.getNetwork());
        result.setSamplingStopped(current.isSamplingStopped());
        result.setSamplingWarning(current.getSamplingWarning());
        result.setTrend(current.getTrend().stream().filter(point -> point.getTime() > lastTrendTime).toList());
        return result;
    }

    private long latestTrendTime(SystemMonitorResult result) {
        return result.getTrend().stream().mapToLong(MonitorTrendPoint::getTime).max().orElse(0);
    }

    private void close(Subscription subscription) {
        subscriptions.remove(subscription);
        subscription.emitter.complete();
    }

    @PreDestroy
    public void shutdown() {
        subscriptions.forEach(this::close);
        sendExecutor.shutdownNow();
    }

    private static final class Subscription {

        private final SseEmitter emitter;

        private final String token;

        private final long intervalMillis;

        private final AtomicBoolean sending = new AtomicBoolean();

        private long lastTrendTime;

        private volatile long nextMetricsAt;

        private volatile long lastSentAt;

        private Subscription(SseEmitter emitter, String token, long intervalMillis, long now) {
            this.emitter = emitter;
            this.token = token;
            this.intervalMillis = intervalMillis;
            this.nextMetricsAt = now + intervalMillis;
            this.lastSentAt = now;
        }

    }

}