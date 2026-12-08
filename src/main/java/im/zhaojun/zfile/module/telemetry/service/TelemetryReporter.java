package im.zhaojun.zfile.module.telemetry.service;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.telemetry.config.TelemetryProperties;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 匿名使用统计后台上报器。
 *
 * <p>所有采集和网络异常均被隔离，上报失败不会影响应用启动、授权状态或业务请求。
 *
 * @author zhaojun
 */
@Component
public class TelemetryReporter {

    private static final Duration INTERVAL = Duration.ofHours(6);

    private static final Duration INITIAL_DELAY_MIN = Duration.ofMinutes(5);

    private static final Duration INITIAL_DELAY_MAX = Duration.ofMinutes(15);

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private static final Duration FIRST_RETRY_DELAY = Duration.ofHours(1);

    private static final Duration SECOND_RETRY_DELAY = Duration.ofHours(3);

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "zfile-telemetry");
        thread.setDaemon(true);
        return thread;
    });

    private final String sessionId = UUID.randomUUID().toString();

    private int consecutiveFailures;

    @Resource
    private TelemetryProperties telemetryProperties;

    @Resource
    private TelemetrySnapshotService snapshotService;

    /**
     * 应用就绪后按随机延迟启动首次上报。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (!telemetryProperties.isReportEnabled()) {
            return;
        }
        executor.schedule(this::reportAndScheduleNext,
                randomDelayMillis(INITIAL_DELAY_MIN, INITIAL_DELAY_MAX), TimeUnit.MILLISECONDS);
    }

    private void reportAndScheduleNext() {
        if (!telemetryProperties.isReportEnabled() || executor.isShutdown()) {
            return;
        }

        boolean success = false;
        try {
            ObjectNode snapshot = snapshotService.buildSnapshot(sessionId);
            RestClientHandle handle = RestClientSupport.createHandle(builder -> builder
                    .connectTimeout(REQUEST_TIMEOUT)
                    .readTimeout(REQUEST_TIMEOUT)
                    .followRedirects(true));
            handle.getRestClient().post()
                    .uri(RestClientSupport.toUri(telemetryProperties.getEndpoint().trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(JsonUtil.toJson(snapshot))
                    .retrieve()
                    .toBodilessEntity();
            success = true;
            consecutiveFailures = 0;
        } catch (Exception ignored) {
            consecutiveFailures++;
        } finally {
            if (!executor.isShutdown()) {
                long nextDelay = success
                        ? jitteredIntervalMillis(INTERVAL)
                        : retryDelayMillis(consecutiveFailures, INTERVAL);
                executor.schedule(this::reportAndScheduleNext,
                        nextDelay, TimeUnit.MILLISECONDS);
            }
        }
    }

    long retryDelayMillis(int failures, Duration interval) {
        Duration retryDelay;
        if (failures <= 1) {
            retryDelay = FIRST_RETRY_DELAY;
        } else if (failures == 2) {
            retryDelay = SECOND_RETRY_DELAY;
        } else {
            retryDelay = interval;
        }
        return Math.min(retryDelay.toMillis(), interval.toMillis());
    }

    long randomDelayMillis(Duration min, Duration max) {
        long minMillis = min.toMillis();
        long maxMillis = max.toMillis();
        if (maxMillis <= minMillis) {
            return minMillis;
        }
        return ThreadLocalRandom.current().nextLong(minMillis, maxMillis + 1);
    }

    long jitteredIntervalMillis(Duration interval) {
        long intervalMillis = interval.toMillis();
        long jitter = Math.min(Duration.ofMinutes(30).toMillis(), intervalMillis / 10);
        if (jitter <= 0) {
            return intervalMillis;
        }
        return intervalMillis + ThreadLocalRandom.current().nextLong(-jitter, jitter + 1);
    }

    /**
     * 停止后台调度器。
     */
    @PreDestroy
    public void destroy() {
        executor.shutdownNow();
    }

}