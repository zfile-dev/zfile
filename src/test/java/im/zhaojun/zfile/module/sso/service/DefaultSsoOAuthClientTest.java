package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.function.ThrowingConsumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("DefaultSsoOAuthClient 管理员配置端点请求")
class DefaultSsoOAuthClientTest {

    private TestHttpServer server;

    private TestHttpServer.RequestCounter counter;

    @BeforeEach
    void setUp() throws IOException {
        server = new TestHttpServer();
        counter = server.enqueueCounter("/sso");
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ssoRequests")
    @DisplayName("通过本地域名访问管理员配置的 SSO 服务")
    void localTarget_shouldSendRequest(String operation, ThrowingConsumer<String> request) throws Throwable {
        request.accept(server.url("/sso").replace("127.0.0.1", "localhost"));

        assertThat(counter.getCount()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ssoRequests")
    @DisplayName("SSO 服务重定向到回环地址时完成请求")
    void localRedirect_shouldSendRequest(String operation, ThrowingConsumer<String> request) throws Throwable {
        server.enqueueRedirect("/redirect", 307, server.url("/sso"));

        request.accept(server.url("/redirect").replace("127.0.0.1", "localhost"));

        assertThat(counter.getCount()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("invalidSsoRequests")
    @DisplayName("端点格式无效时返回参数错误")
    void invalidEndpoint_shouldReject(String operation, ThrowingConsumer<String> request, String url) {
        assertThatThrownBy(() -> request.accept(url))
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.BIZ_BAD_REQUEST.getCode()));
        assertThat(counter.getCount()).isZero();
    }

    static Stream<Arguments> invalidSsoRequests() {
        return ssoRequests().flatMap(arguments -> Stream.of(
                "file:///etc/passwd", "/sso", "http://", "http://user:password@localhost/sso")
                .map(url -> Arguments.of(arguments.get()[0], arguments.get()[1], url)));
    }

    static Stream<Arguments> ssoRequests() {
        DefaultSsoOAuthClient client = new DefaultSsoOAuthClient();
        return Stream.of(
                Arguments.of("requestToken", (ThrowingConsumer<String>) url ->
                        client.requestToken(url, Map.of("grant_type", "authorization_code"))),
                Arguments.of("requestUserInfo", (ThrowingConsumer<String>) url -> client.requestUserInfo(url, "token")),
                Arguments.of("requestDocument", (ThrowingConsumer<String>) client::requestDocument));
    }

}