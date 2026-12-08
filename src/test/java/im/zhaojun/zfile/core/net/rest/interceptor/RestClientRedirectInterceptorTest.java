package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.core.net.ssrf.OutboundUrlGuard;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.InetAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RestClientRedirectInterceptor 重定向拦截器测试类。
 *
 * <p>测试各种重定向状态码（301/302/303/307/308）的处理逻辑。</p>
 */
@DisplayName("RestClientRedirectInterceptor 重定向拦截器测试")
class RestClientRedirectInterceptorTest {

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

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            "301, GET, GET",
            "301, POST, GET",
            "302, GET, GET",
            "302, POST, GET",
            "303, POST, GET",
            "303, PUT, GET",
            "307, GET, GET",
            "307, POST, POST",
            "307, PUT, PUT",
            "308, POST, POST",
            "308, DELETE, DELETE"
    })
    @DisplayName("跟随重定向时 303 一律改为 GET，301/302 把 POST 改为 GET，307/308 保持原方法")
    void redirect_shouldFollowWithExpectedMethod(int status, String method, String expectedMethod) {
        String path = "/redirect-" + status + "-" + method;
        server.enqueueHandler(path + "-target", exchange -> "method=" + exchange.getRequestMethod());
        server.enqueueRedirect(path, status, server.url(path + "-target"));
        RestClientHandle handle = manager.create(builder -> builder
                .storageKey("redirect-" + status + "-" + method)
                .followRedirects(true));

        RestClient.RequestBodySpec request = handle.getRestClient().method(HttpMethod.valueOf(method))
                .uri(server.url(path));
        if ("POST".equals(method) || "PUT".equals(method)) {
            request.contentType(MediaType.TEXT_PLAIN).body("test");
        }
        String response = request.retrieve().body(String.class);

        assertThat(response).isEqualTo("method=" + expectedMethod);
    }

    @Nested
    @DisplayName("最大重定向次数限制测试")
    class MaxRedirectsTest {

        @ParameterizedTest(name = "maxRedirects={0}")
        @ValueSource(ints = {0, 1, 3})
        @DisplayName("跳转次数超过 maxRedirects 时抛出异常")
        void exceedMaxRedirects_shouldThrowException(int maxRedirects) {
            String prefix = "/redirect-exceed-" + maxRedirects + "-";
            for (int hop = 0; hop <= maxRedirects; hop++) {
                server.enqueueRedirect(prefix + hop, 302, server.url(prefix + (hop + 1)));
            }
            server.enqueue(prefix + (maxRedirects + 1), "unreachable");
            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("redirect-exceed-" + maxRedirects)
                    .followRedirects(true)
                    .maxRedirects(maxRedirects));

            assertThatThrownBy(() ->
                    handle.getRestClient().get().uri(server.url(prefix + 0)).retrieve().body(String.class)
            ).isInstanceOf(RestClientException.class)
                    .hasMessageContaining("超过最大跳转次数");
        }

        @Test
        @DisplayName("刚好达到最大重定向次数应成功")
        void exactlyMaxRedirects_shouldSucceed() {
            server.enqueueRedirect("/redirect-chain-1", 302, server.url("/redirect-chain-2"));
            server.enqueueRedirect("/redirect-chain-2", 302, server.url("/redirect-chain-3"));
            server.enqueueRedirect("/redirect-chain-3", 302, server.url("/redirect-chain-target"));
            server.enqueue("/redirect-chain-target", "final");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("redirect-chain")
                    .followRedirects(true)
                    .maxRedirects(3)
            );

            String response = handle.getRestClient().get()
                    .uri(server.url("/redirect-chain-1"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("final");
        }

    }

    @Nested
    @DisplayName("禁用重定向测试")
    class DisableRedirectTest {

        @Test
        @DisplayName("禁用重定向时应返回 3xx 状态码")
        void disableRedirect_shouldReturn3xxStatus() {
            server.enqueueRedirect("/no-follow", 302, server.url("/no-follow-target"));
            server.enqueue("/no-follow-target", "target");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("no-follow")
                    .followRedirects(false)
            );

            Integer status = handle.getRestClient().get()
                    .uri(server.url("/no-follow"))
                    .exchange((request, response) -> response.getStatusCode().value());

            assertThat(status).isEqualTo(302);
        }

    }

    @Nested
    @DisplayName("相对路径重定向测试")
    class RelativePathRedirectTest {

        @Test
        @DisplayName("相对路径 Location 应正确解析")
        void relativePath_shouldResolveCorrectly() {
            server.enqueueRedirect("/relative-start", 302, "/relative-target");
            server.enqueue("/relative-target", "relative-success");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("relative")
                    .followRedirects(true)
            );

            String response = handle.getRestClient().get()
                    .uri(server.url("/relative-start"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("relative-success");
        }

    }

    @Nested
    @DisplayName("边界情况测试")
    class EdgeCaseTest {

        @Test
        @DisplayName("无 Location 头的重定向按原 URL 重发，直到超过最大跳转次数")
        void noLocationHeader_shouldUseOriginalUrl() {
            server.enqueueHandler("/no-location", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "text/plain");
                try {
                    exchange.sendResponseHeaders(302, -1);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                exchange.close();
                return "";
            });

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("no-location")
                    .followRedirects(true)
                    .maxRedirects(1)
            );

            assertThatThrownBy(() ->
                    handle.getRestClient().get().uri(server.url("/no-location")).retrieve().body(String.class)
            ).isInstanceOf(RestClientException.class)
                    .hasMessageContaining("超过最大跳转次数");
        }

    }

    @Nested
    @DisplayName("出站地址守卫")
    class OutboundUrlGuardTest {

        /**
         * 测试服务器监听回环地址，这里把 127.0.0.1 解析为公网地址放行，其余主机按真实解析结果判定，
         * 从而在不依赖外网的前提下模拟公网源站与内网跳转目标。
         */
        private final OutboundUrlGuard guard = new OutboundUrlGuard(host -> {
            if ("127.0.0.1".equals(host)) {
                return new InetAddress[]{InetAddress.getByName("203.0.113.10")};
            }
            return InetAddress.getAllByName(host);
        });

        @Test
        @DisplayName("守卫放行的重定向正常跟随")
        void allowedRedirect_shouldFollow() {
            server.enqueue("/guard-allowed-target", "target-content");
            server.enqueueRedirect("/guard-allowed", 302, server.url("/guard-allowed-target"));

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("guard-allowed")
                    .outboundUrlGuard(guard)
            );

            String response = handle.getRestClient().get()
                    .uri(server.url("/guard-allowed"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("target-content");
        }

        @Test
        @DisplayName("重定向目标为内网地址时阻断且不发起跳转请求")
        void internalRedirectTarget_shouldReject() {
            server.enqueueRedirect("/guard-block", 302, "http://10.255.255.1/internal");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("guard-block")
                    .outboundUrlGuard(guard)
            );

            assertThatThrownBy(() -> handle.getRestClient().get()
                    .uri(server.url("/guard-block"))
                    .retrieve()
                    .body(String.class)
            ).isInstanceOfSatisfying(BizException.class,
                    e -> assertThat(e.getCode()).isEqualTo("43062"));
        }

        @Test
        @DisplayName("初始地址为内网地址时阻断")
        void internalInitialUrl_shouldReject() {
            server.enqueue("/guard-initial", "unreachable");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("guard-initial")
                    .outboundUrlGuard(OutboundUrlGuard.DEFAULT)
            );

            assertThatThrownBy(() -> handle.getRestClient().get()
                    .uri(server.url("/guard-initial"))
                    .retrieve()
                    .body(String.class)
            ).isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("不配置守卫的链路不受地址规则影响")
        void noGuard_shouldKeepOriginalBehavior() {
            server.enqueue("/guard-none", "plain-content");

            RestClientHandle handle = manager.create(builder -> builder.storageKey("guard-none"));

            String response = handle.getRestClient().get()
                    .uri(server.url("/guard-none"))
                    .retrieve()
                    .body(String.class);

            assertThat(response).isEqualTo("plain-content");
        }

    }

}