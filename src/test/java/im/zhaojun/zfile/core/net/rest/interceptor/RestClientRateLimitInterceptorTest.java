package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer.TimestampRecorder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用真实 HTTP 服务器验证限流拦截器的请求间隔。时间断言只取理论下界的一定比例，避免受调度抖动影响。
 */
@DisplayName("RestClientRateLimitInterceptor 限流拦截器测试")
class RestClientRateLimitInterceptorTest {

    private static TestHttpServer server;

    private RestClientManager manager;

    @BeforeAll
    static void startServer() throws IOException {
        server = new TestHttpServer();
        server.start();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        manager = new RestClientManager();
    }

    @ParameterizedTest(name = "QPS={0} 时连续 {1} 次请求的间隔不小于 1/QPS 的 90%")
    @CsvSource({
            "0.5, 2",
            "2, 4",
            "5, 5",
            "10, 9"
    })
    @DisplayName("连续请求按 1/QPS 的固定间隔放行")
    void sequentialRequests_shouldBeSpacedByInterval(double qps, int requestCount) {
        String path = "/sequential-" + qps;
        TimestampRecorder recorder = server.enqueueTimestamped(path);
        RestClientHandle handle = manager.create(builder -> builder
                .storageKey("sequential-" + qps)
                .rateLimitQps(qps));

        // 预热请求占用首个时间槽，之后每次请求都必须等待一个完整间隔。
        handle.getRestClient().get().uri(server.url(path)).retrieve().body(String.class);
        recorder.getTimestamps().clear();
        for (int i = 0; i < requestCount; i++) {
            handle.getRestClient().get().uri(server.url(path)).retrieve().body(String.class);
        }

        long minIntervalNanos = (long) (1_000_000_000L / qps * 0.9);
        List<Long> intervals = recorder.getIntervals();
        assertThat(intervals).hasSize(requestCount - 1)
                .allSatisfy(interval -> assertThat(interval).isGreaterThanOrEqualTo(minIntervalNanos));
    }

    @Test
    @DisplayName("并发请求共享同一时间槽序列，总耗时不小于全部间隔之和")
    void concurrentRequests_shouldStillRateLimit() throws InterruptedException {
        server.enqueue("/concurrent", "ok");
        AtomicInteger successCount = new AtomicInteger(0);
        RestClientHandle handle = manager.create(builder -> builder
                .storageKey("concurrent-test")
                .rateLimitQps(5.0));

        handle.getRestClient().get().uri(server.url("/concurrent")).retrieve().body(String.class);

        int threadCount = 5;
        int requestsPerThread = 4;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        for (int j = 0; j < requestsPerThread; j++) {
                            handle.getRestClient().get().uri(server.url("/concurrent")).retrieve().body(String.class);
                            successCount.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            long startTime = System.nanoTime();
            startLatch.countDown();
            boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
            long elapsedMs = (System.nanoTime() - startTime) / 1_000_000;

            assertThat(completed).isTrue();
            assertThat(successCount.get()).isEqualTo(threadCount * requestsPerThread);
            // 预热后的 20 个请求各自需要一个 200ms 时间槽，首个槽距预热不足一个间隔，理论下界约 3800ms。
            assertThat(elapsedMs).isGreaterThanOrEqualTo(3000L);
        } finally {
            executor.shutdownNow();
        }
    }

}