package im.zhaojun.zfile.core.net.rest.interceptor;

import ch.qos.logback.classic.Level;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import im.zhaojun.zfile.core.net.rest.logging.HttpWireLogContext;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import im.zhaojun.zfile.core.net.rest.testutil.LogCapture;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RestClientLoggingInterceptor 日志拦截器测试类。
 *
 * <p>使用 LogCapture 工具验证各级别日志输出内容。</p>
 */
@DisplayName("RestClientLoggingInterceptor 日志拦截器测试")
class RestClientLoggingInterceptorTest {

    private static TestHttpServer server;

    private RestClientManager manager;

    private LogCapture logCapture;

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
        logCapture = LogCapture.forClass(RestClientLoggingInterceptor.class);
    }

    @AfterEach
    void tearDown() {
        if (logCapture != null) {
            logCapture.close();
        }
        HttpWireLogContext.clear();
    }

    @Nested
    @DisplayName("NONE 级别测试")
    class NoneLevelTest {

        @Test
        @DisplayName("NONE 级别不应输出任何日志")
        void noneLevel_shouldNotOutputAnyLog() {
            server.enqueue("/log-none", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("log-none-test")
                    .logLevel(HttpLogLevel.NONE)
            );

            handle.getRestClient().get().uri(server.url("/log-none")).retrieve().body(String.class);

            assertThat(logCapture.isEmpty()).isTrue();
        }

    }

    @Nested
    @DisplayName("BASIC 级别测试")
    class BasicLevelTest {

        @Test
        @DisplayName("BASIC 级别应输出请求方法、URL、状态码和耗时")
        void basicLevel_shouldOutputMethodUrlStatusDuration() {
            server.enqueue("/log-basic", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("basic-test")
                    .logLevel(HttpLogLevel.BASIC)
            );

            handle.getRestClient().get().uri(server.url("/log-basic")).retrieve().body(String.class);

            List<String> messages = logCapture.getMessages(Level.INFO);
            assertThat(messages).hasSize(1);

            String log = messages.get(0);
            // 验证包含关键信息
            assertThat(log).contains("[RestClient]");
            assertThat(log).contains("storage=basic-test");
            assertThat(log).contains("GET");
            assertThat(log).contains("/log-basic");
            assertThat(log).contains("200");
            assertThat(log).containsPattern("\\d+ms");  // 耗时
        }

        @Test
        @DisplayName("BASIC 级别不应输出请求头和请求体")
        void basicLevel_shouldNotOutputHeadersAndBody() {
            server.enqueueJson("/log-basic-no-details", "{\"key\":\"value\"}");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("basic-no-details")
                    .logLevel(HttpLogLevel.BASIC)
            );

            handle.getRestClient().get().uri(server.url("/log-basic-no-details")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).doesNotContain("Request-Headers");
            assertThat(log).doesNotContain("Response-Headers");
            assertThat(log).doesNotContain("Request-Body");
            assertThat(log).doesNotContain("Response-Body");
        }

        @Test
        @DisplayName("BASIC 级别异常时应输出 ERROR 和异常信息")
        void basicLevel_exceptionShouldOutputError() {
            // 注册一个会导致连接重置的端点
            server.enqueueConnectionReset("/log-basic-error");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("basic-error")
                    .logLevel(HttpLogLevel.BASIC)
            );

            assertThatThrownBy(() ->
                    handle.getRestClient().get().uri(server.url("/log-basic-error")).retrieve().body(String.class)
            ).isInstanceOf(Exception.class);

            // 应该有 WARN 级别的日志
            List<String> warnMessages = logCapture.getMessages(Level.WARN);
            assertThat(warnMessages).isNotEmpty();
            String warnLog = warnMessages.get(0);
            assertThat(warnLog).contains("ERROR");
        }

    }

    @Nested
    @DisplayName("HEADERS 级别测试")
    class HeadersLevelTest {

        @Test
        @DisplayName("HEADERS 级别应输出请求头和响应头")
        void headersLevel_shouldOutputHeaders() {
            server.enqueue("/log-headers", 200, "ok", "text/plain");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("headers-test")
                    .logLevel(HttpLogLevel.HEADERS)
            );

            handle.getRestClient().get()
                    .uri(server.url("/log-headers"))
                    .header("X-Custom-Header", "custom-value")
                    .retrieve()
                    .body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).containsIgnoringCase("Request-Headers");
            assertThat(log).containsIgnoringCase("Response-Headers");
            assertThat(log).containsIgnoringCase("Content-Type");
        }

        @Test
        @DisplayName("HEADERS 级别不应输出请求体和响应体")
        void headersLevel_shouldNotOutputBody() {
            server.enqueueJson("/log-headers-no-body", "{\"key\":\"value\"}");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("headers-no-body")
                    .logLevel(HttpLogLevel.HEADERS)
            );

            handle.getRestClient().get().uri(server.url("/log-headers-no-body")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).doesNotContain("Request-Body");
            assertThat(log).doesNotContain("Response-Body");
        }

    }

    @Nested
    @DisplayName("BODY 级别测试")
    class BodyLevelTest {

        @Test
        @DisplayName("BODY 级别应输出完整的请求和响应信息")
        void bodyLevel_shouldOutputFullDetails() {
            server.enqueueJson("/log-body", "{\"response\":\"data\"}");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("body-test")
                    .logLevel(HttpLogLevel.BODY)
            );

            handle.getRestClient().get().uri(server.url("/log-body")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("Request-Headers");
            assertThat(log).contains("Response-Headers");
            assertThat(log).contains("Response-Body");
            assertThat(log).contains("{\"response\":\"data\"}");
        }

        @Test
        @DisplayName("BODY 级别 POST 请求应输出请求体")
        void bodyLevel_postShouldOutputRequestBody() {
            server.enqueue("/log-body-post", "received");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("body-post")
                    .logLevel(HttpLogLevel.BODY)
            );

            String requestBody = "{\"name\":\"test\"}";
            handle.getRestClient().post()
                    .uri(server.url("/log-body-post"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("Request-Body");
            assertThat(log).contains(requestBody);
        }

        @Test
        @DisplayName("BODY 级别应正确处理中文内容")
        void bodyLevel_shouldHandleChineseContent() {
            String chineseResponse = "{\"message\":\"你好世界\"}";
            server.enqueueJson("/log-body-chinese", chineseResponse);

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("body-chinese")
                    .logLevel(HttpLogLevel.BODY)
            );

            handle.getRestClient().get().uri(server.url("/log-body-chinese")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("你好世界");
        }

    }

    @Nested
    @DisplayName("敏感信息脱敏测试")
    class SensitiveInfoMaskingTest {

        @Test
        @DisplayName("Authorization 头应被脱敏为 ***")
        void authorizationHeader_shouldBeMasked() {
            server.enqueue("/log-auth", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("auth-mask")
                    .logLevel(HttpLogLevel.HEADERS)
            );

            handle.getRestClient().get()
                    .uri(server.url("/log-auth"))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer secret-token-12345")
                    .retrieve()
                    .body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("Authorization");
            assertThat(log).contains("***");
            assertThat(log).doesNotContain("secret-token-12345");
            assertThat(log).doesNotContain("Bearer");
        }

        @Test
        @DisplayName("Proxy-Authorization 头应被脱敏为 ***")
        void proxyAuthorizationHeader_shouldBeMasked() {
            server.enqueue("/log-proxy-auth", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("proxy-auth-mask")
                    .logLevel(HttpLogLevel.HEADERS)
            );

            handle.getRestClient().get()
                    .uri(server.url("/log-proxy-auth"))
                    .header("Proxy-Authorization", "Basic dXNlcjpwYXNz")
                    .retrieve()
                    .body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).doesNotContain("dXNlcjpwYXNz");
        }

    }

    @Nested
    @DisplayName("非默认配置显示测试")
    class NonDefaultConfigDisplayTest {

        @Test
        @DisplayName("skipSsl=true 时应在日志中显示")
        void skipSslTrue_shouldShowInLog() {
            server.enqueue("/log-skip-ssl", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("skip-ssl")
                    .logLevel(HttpLogLevel.BASIC)
                    .skipSslVerification(true)
            );

            handle.getRestClient().get().uri(server.url("/log-skip-ssl")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("skipSsl=true");
        }

        @Test
        @DisplayName("禁用重定向时应在日志中显示")
        void redirectDisabled_shouldShowInLog() {
            server.enqueue("/log-no-redirect", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("no-redirect")
                    .logLevel(HttpLogLevel.BASIC)
                    .followRedirects(false)
            );

            handle.getRestClient().get().uri(server.url("/log-no-redirect")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("redirect=disabled");
        }

        @Test
        @DisplayName("自定义最大重定向次数应在日志中显示")
        void customMaxRedirects_shouldShowInLog() {
            server.enqueue("/log-max-redirects", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("max-redirects")
                    .logLevel(HttpLogLevel.BASIC)
                    .maxRedirects(5)
            );

            handle.getRestClient().get().uri(server.url("/log-max-redirects")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("redirect=follow(5)");
        }

        @Test
        @DisplayName("默认配置不应显示额外信息")
        void defaultConfig_shouldNotShowExtraInfo() {
            server.enqueue("/log-default", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("default-config")
                    .logLevel(HttpLogLevel.BASIC)
                    // 使用默认值
            );

            handle.getRestClient().get().uri(server.url("/log-default")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            // 默认配置不应显示 skipSsl、redirect 等
            assertThat(log).doesNotContain("skipSsl");
            assertThat(log).doesNotContain("redirect=");
        }

    }

    @Nested
    @DisplayName("Body 截断和格式化测试")
    class BodyTruncationTest {

        @Test
        @DisplayName("超长响应体应被截断")
        void longResponseBody_shouldBeTruncated() {
            // 创建超过默认 2048 字节的响应
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 500; i++) {
                sb.append("ABCDEFGHIJ");  // 5000 字节
            }
            server.enqueue("/log-long-body", sb.toString());

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("long-body")
                    .logLevel(HttpLogLevel.BODY)
                    .logMaxBody(100)  // 限制为 100 字节
            );

            handle.getRestClient().get().uri(server.url("/log-long-body")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("truncated");
            assertThat(log).contains("5000 bytes");
        }

        @Test
        @DisplayName("二进制响应应显示 [binary stream]")
        void binaryResponse_shouldShowBinaryStream() {
            // 使用图片类型
            server.enqueue("/log-binary", 200, "fake-binary-data", "image/png");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("binary")
                    .logLevel(HttpLogLevel.BODY)
            );

            handle.getRestClient().get().uri(server.url("/log-binary")).retrieve().body(byte[].class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("[binary stream]");
        }

    }

    @Nested
    @DisplayName("maxLogLevel 约束测试")
    class MaxLogLevelTest {

        @Test
        @DisplayName("maxLogLevel 应约束实际日志级别")
        void maxLogLevel_shouldConstrainActualLevel() {
            server.enqueueJson("/log-max-level", "{\"key\":\"value\"}");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("max-level")
                    .logLevel(HttpLogLevel.BODY)
                    .maxLogLevel(HttpLogLevel.BASIC)  // 约束为 BASIC
            );

            handle.getRestClient().get().uri(server.url("/log-max-level")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            // BASIC 级别不应包含 Body
            assertThat(log).doesNotContain("Response-Body");
            assertThat(log).doesNotContain("{\"key\":\"value\"}");
        }

    }

    @Nested
    @DisplayName("日志格式验证测试")
    class LogFormatTest {

        @Test
        @DisplayName("BASIC 级别应为单行格式")
        void basicLevel_shouldBeSingleLine() {
            server.enqueue("/log-single-line", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("single-line")
                    .logLevel(HttpLogLevel.BASIC)
            );

            handle.getRestClient().get().uri(server.url("/log-single-line")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            // BASIC 级别应该是单行，不包含换行符（分隔线）
            assertThat(log).doesNotContain("--------");
        }

        @Test
        @DisplayName("HEADERS/BODY 级别应包含分隔线")
        void headersBodyLevel_shouldContainSeparator() {
            server.enqueue("/log-separator", "ok");

            RestClientHandle handle = manager.create(builder -> builder
                    .storageKey("separator")
                    .logLevel(HttpLogLevel.HEADERS)
            );

            handle.getRestClient().get().uri(server.url("/log-separator")).retrieve().body(String.class);

            String log = logCapture.findFirst("[RestClient]");
            assertThat(log).contains("--------");
        }

    }

    @Nested
    @DisplayName("Wire 请求头上下文清理测试")
    class WireLogContextCleanupTest {

        @ParameterizedTest(name = "[{index}] {0}")
        @EnumSource(HttpLogLevel.class)
        @DisplayName("请求成功后应清理当前线程的 Wire 请求头")
        void intercept_success_shouldClearWireHeaders(HttpLogLevel level) throws IOException {
            ClientHttpRequestExecution execution = (request, body) -> {
                HttpWireLogContext.set(wireHeaders());
                return new MockClientHttpResponse(new byte[0], HttpStatus.OK);
            };

            interceptor(level).intercept(request(), new byte[0], execution);

            assertThat(HttpWireLogContext.get()).isNull();
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @EnumSource(HttpLogLevel.class)
        @DisplayName("请求抛出 IOException 后应清理当前线程的 Wire 请求头")
        void intercept_ioException_shouldClearWireHeaders(HttpLogLevel level) {
            ClientHttpRequestExecution execution = (request, body) -> {
                HttpWireLogContext.set(wireHeaders());
                throw new IOException("connection reset");
            };

            assertThatThrownBy(() -> interceptor(level).intercept(request(), new byte[0], execution))
                    .isInstanceOf(IOException.class)
                    .hasMessage("connection reset");
            assertThat(HttpWireLogContext.get()).isNull();
        }

        private RestClientLoggingInterceptor interceptor(HttpLogLevel level) {
            return new RestClientLoggingInterceptor(RestClientProfile.builder()
                    .storageKey("wire-cleanup")
                    .logLevel(level)
                    .build());
        }

        private MockClientHttpRequest request() {
            return new MockClientHttpRequest(HttpMethod.GET, URI.create("http://127.0.0.1/wire"));
        }

        private HttpHeaders wireHeaders() {
            HttpHeaders headers = new HttpHeaders();
            headers.add("X-Wire", "1");
            return headers;
        }

    }

}