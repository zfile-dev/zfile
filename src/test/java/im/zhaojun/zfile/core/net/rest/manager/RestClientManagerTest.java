package im.zhaojun.zfile.core.net.rest.manager;

import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 使用本机 HTTP 服务器验证 RestClientManager 创建的客户端的超时、连接池与 User-Agent 行为。
 */
@DisplayName("RestClientManager 测试")
class RestClientManagerTest {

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

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("User-Agent 透传测试")
    class UserAgentForwardingTest {

        @Test
        @DisplayName("Web 请求的 User-Agent 应透传到出站请求")
        void userAgent_webRequest_shouldForward() {
            server.enqueueHandler("/user-agent-forward", exchange ->
                    exchange.getRequestHeaders().getFirst(HttpHeaders.USER_AGENT));
            bindWebRequest("Mozilla/5.0 ZFile-Test");

            String userAgent = executeUserAgentRequest("/user-agent-forward");

            assertThat(userAgent).isEqualTo("Mozilla/5.0 ZFile-Test");
        }

        @Test
        @DisplayName("出站请求显式设置的 User-Agent 不应被覆盖")
        void userAgent_explicitOutboundHeader_shouldTakePrecedence() {
            server.enqueueHandler("/user-agent-explicit", exchange ->
                    exchange.getRequestHeaders().getFirst(HttpHeaders.USER_AGENT));
            bindWebRequest("Mozilla/5.0 Incoming");

            RestClientHandle handle = manager.create(builder -> builder.storageKey("user-agent-explicit"));
            String userAgent = handle.getRestClient().get()
                    .uri(server.url("/user-agent-explicit"))
                    .header(HttpHeaders.USER_AGENT, "ZFile-Explicit/1.0")
                    .retrieve()
                    .body(String.class);

            assertThat(userAgent).isEqualTo("ZFile-Explicit/1.0");
        }

        @Test
        @DisplayName("没有 Web 请求上下文时应保留 Apache 默认 User-Agent")
        void userAgent_noWebRequest_shouldKeepApacheDefault() {
            server.enqueueHandler("/user-agent-default", exchange ->
                    exchange.getRequestHeaders().getFirst(HttpHeaders.USER_AGENT));

            String userAgent = executeUserAgentRequest("/user-agent-default");

            assertThat(userAgent).startsWith("Apache-HttpClient/");
        }

        @Test
        @DisplayName("Web 请求未携带 User-Agent 时应保留 Apache 默认值")
        void userAgent_blankIncomingHeader_shouldKeepApacheDefault() {
            server.enqueueHandler("/user-agent-blank", exchange ->
                    exchange.getRequestHeaders().getFirst(HttpHeaders.USER_AGENT));
            bindWebRequest(" ");

            String userAgent = executeUserAgentRequest("/user-agent-blank");

            assertThat(userAgent).startsWith("Apache-HttpClient/");
        }

        private String executeUserAgentRequest(String path) {
            RestClientHandle handle = manager.create(builder -> builder.storageKey("user-agent"));
            return handle.getRestClient().get()
                    .uri(server.url(path))
                    .retrieve()
                    .body(String.class);
        }

        private void bindWebRequest(String userAgent) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.USER_AGENT, userAgent);
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        }

    }

    @Nested
    @DisplayName("连接超时测试")
    class ConnectTimeoutTest {

        @Test
        @DisplayName("连接正常时不应超时")
        void normalConnection_shouldNotTimeout() {
            server.enqueue("/connect-ok", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("connect-ok")
                    .connectTimeout(Duration.ofSeconds(5))
            );

            String response = handle.getRestClient().get()
                    .uri(server.url("/connect-ok"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("ok");
        }

    }

    @Nested
    @DisplayName("读取超时测试")
    class ReadTimeoutTest {

        @Test
        @DisplayName("读取超时应在指定时间内抛出异常")
        void readTimeout_shouldThrowWithinSpecifiedTime() {
            // 服务器延迟 5 秒响应
            server.enqueueReadTimeout("/read-timeout-5s", 5000);

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("read-timeout")
                    .readTimeout(Duration.ofMillis(500))  // 500ms 超时
            );

            long startTime = System.currentTimeMillis();

            assertThatThrownBy(() ->
                    handle.getRestClient().get()
                            .uri(server.url("/read-timeout-5s"))
                            .retrieve()
                            .body(String.class)
            ).isInstanceOf(ResourceAccessException.class);

            long elapsed = System.currentTimeMillis() - startTime;
            // 下限取超时配置的 0.8 倍；上限须明显小于服务端延迟，证明是客户端超时而非等到响应。
            assertThat(elapsed).isBetween(400L, 4500L);
        }

        @Test
        @DisplayName("长读取超时应允许慢响应")
        void longReadTimeout_shouldAllowSlowResponse() {
            server.enqueueDelayed("/read-slow", 1000, "slow-response");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("read-long")
                    .readTimeout(Duration.ofSeconds(5))
            );

            String response = handle.getRestClient().get()
                    .uri(server.url("/read-slow"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("slow-response");
        }

    }

    @Nested
    @DisplayName("连接池测试")
    class ConnectionPoolTest {

        @Test
        @DisplayName("连接池上限内的并发请求全部成功")
        void concurrentRequests_shouldReuseConnectionPool() throws InterruptedException {
            server.enqueueCounter("/pool-test");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("pool-test")
                    .maxConnTotal(100)
                    .maxConnPerRoute(50)
            );

            // 预热
            handle.getRestClient().get().uri(server.url("/pool-test")).retrieve().body(String.class);

            int threadCount = 20;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(threadCount);
            AtomicInteger successCount = new AtomicInteger(0);

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String response = handle.getRestClient().get()
                                .uri(server.url("/pool-test"))
                                .retrieve()
                                .body(String.class);
                        if (response != null) {
                            successCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        // 忽略
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertThat(completed).isTrue();
            assertThat(successCount.get()).isEqualTo(threadCount);
        }

        @Test
        @DisplayName("超过最大连接数时应排队等待")
        void exceedMaxConnections_shouldQueue() throws InterruptedException {
            // 每个请求延迟 500ms
            server.enqueueDelayed("/pool-limit", 500, "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("pool-limit")
                    .maxConnTotal(2)  // 只允许 2 个连接
                    .maxConnPerRoute(2)
            );

            // 预热
            handle.getRestClient().get().uri(server.url("/pool-limit")).retrieve().body(String.class);

            int threadCount = 4;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(threadCount);
            List<Long> completionTimes = new ArrayList<>();

            long startTime = System.currentTimeMillis();

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        handle.getRestClient().get().uri(server.url("/pool-limit")).retrieve().body(String.class);
                        synchronized (completionTimes) {
                            completionTimes.add(System.currentTimeMillis() - startTime);
                        }
                    } catch (Exception e) {
                        // 忽略
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertThat(completed).isTrue();

            // 4 个请求、最多 2 个连接、每个 500ms，至少需要两批，下限取理论值 1000ms 的 0.8 倍。
            long maxTime = completionTimes.stream().max(Long::compareTo).orElse(0L);
            assertThat(maxTime).isGreaterThanOrEqualTo(800L);
        }

    }

    @Nested
    @DisplayName("端口不可达测试")
    class PortUnreachableTest {

        @Test
        @DisplayName("连接到未监听的端口应快速失败")
        void connectToClosedPort_shouldFailFast() throws IOException {
            // 找一个未使用的端口
            int unusedPort;
            try (ServerSocket socket = new ServerSocket(0)) {
                unusedPort = socket.getLocalPort();
            }

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("closed-port")
                    .connectTimeout(Duration.ofSeconds(10))
            );

            long startTime = System.currentTimeMillis();

            assertThatThrownBy(() ->
                    handle.getRestClient().get()
                            .uri("http://localhost:" + unusedPort + "/test")
                            .retrieve()
                            .body(String.class)
            ).isInstanceOf(ResourceAccessException.class);

            long elapsed = System.currentTimeMillis() - startTime;
            // 连接被拒绝应远早于 10 秒连接超时返回。
            assertThat(elapsed).isLessThan(5000L);
        }

    }

}