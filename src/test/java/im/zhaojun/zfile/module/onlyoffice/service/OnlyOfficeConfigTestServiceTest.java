package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link OnlyOfficeConfigTestService} 单元测试。
 *
 * <p>用 JDK 自带的 {@link TestHttpServer} 起本地 DocumentServer 桩，端到端覆盖：
 * 地址连通/健康、密钥正确/错误/过期/异常响应、地址不可达、地址非法。</p>
 *
 * @author zhaojun
 */
@DisplayName("OnlyOfficeConfigTestService 单元测试")
class OnlyOfficeConfigTestServiceTest {

    private static final String HEALTHCHECK_PATH = "/healthcheck";

    private static final String COMMAND_PATH = "/coauthoring/CommandService.ashx";

    /** 桩服务端持有的 inbox secret，校验请求 token 用。 */
    private static final String SERVER_SECRET = "server-secret";

    private final OnlyOfficeConfigTestService service = new OnlyOfficeConfigTestService();

    /**
     * 在 command 端点注册「按 server secret 验签」处理器：验签通过返回 error 0 + version，否则 error 6，
     * 模拟一台启用了 JWT 的真实 DocumentServer。
     *
     * @param   server
     *          测试 HTTP 服务器
     */
    private void enqueueJwtVerifyingCommand(TestHttpServer server) {
        server.enqueueHandler(COMMAND_PATH, exchange -> {
            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                ObjectNode node = JsonUtil.parseObjectNode(body);
                String token = node.path("token").asText("");
                if (token.isBlank()) {
                    return "{\"error\":6}";
                }
                boolean valid = JWTUtil.verify(token, SERVER_SECRET.getBytes(StandardCharsets.UTF_8));
                return valid ? "{\"error\":0,\"version\":\"8.1.3\"}" : "{\"error\":6}";
            } catch (Exception e) {
                return "{\"error\":3}";
            }
        });
    }

    @Test
    @DisplayName("地址健康 + 密钥正确 -> 成功并回填版本")
    void test_healthyAndValidSecret_success() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "true");
            enqueueJwtVerifyingCommand(server);
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertTrue(result.isSuccess(), "地址健康且密钥正确应整体通过");
            assertTrue(result.isUrlReachable());
            assertTrue(result.isDsHealthy());
            assertEquals(Boolean.TRUE, result.getJwtEnabled());
            assertTrue(result.isSecretChecked());
            assertEquals(Boolean.TRUE, result.getSecretValid());
            assertEquals("8.1.3", result.getVersion());
            assertEquals("连接成功，密钥正确", result.getMessage());
            assertNull(result.getSuggestion(), "全部通过时不应给出处理建议");
        }
    }

    @Test
    @DisplayName("healthcheck 返回 false + 密钥正确 -> 建议沿用自检提示")
    void test_unhealthyAndValidSecret_suggestionFromHealthcheck() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "false");
            enqueueJwtVerifyingCommand(server);
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertEquals(Boolean.TRUE, result.getSecretValid());
            assertFalse(result.isDsHealthy());
            assertSuggestionContains(result, "/healthcheck 未返回 true");
        }
    }

    @Test
    @DisplayName("healthcheck 返回 false + 密钥错误 -> 建议同时包含密钥和自检提示")
    void test_unhealthyAndWrongSecret_suggestionCombined() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "false");
            enqueueJwtVerifyingCommand(server);
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), "wrong-secret");

            assertEquals(Boolean.FALSE, result.getSecretValid());
            assertSuggestionContains(result, "JWT 密钥不一致");
            assertSuggestionContains(result, "另外，/healthcheck 未返回 true");
        }
    }

    @Test
    @DisplayName("地址健康 + 密钥错误 -> 密钥校验失败(error 6)")
    void test_healthyAndWrongSecret_secretInvalid() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "true");
            enqueueJwtVerifyingCommand(server);
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), "wrong-secret");

            assertFalse(result.isSuccess(), "密钥不匹配应整体失败");
            assertTrue(result.isUrlReachable());
            assertEquals(Boolean.TRUE, result.getJwtEnabled());
            assertTrue(result.isSecretChecked());
            assertEquals(Boolean.FALSE, result.getSecretValid());
            assertNull(result.getVersion());
            assertSuggestionContains(result, "JWT 密钥不一致");
        }
    }

    @Test
    @DisplayName("地址健康 + 未配置 Secret -> 仅地址结果, 跳过密钥校验")
    void test_healthyNoSecret_urlOnly() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "true");
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), "");

            assertTrue(result.isSuccess(), "地址健康且无需校验密钥时应通过");
            assertTrue(result.isUrlReachable());
            assertTrue(result.isDsHealthy());
            assertNull(result.getJwtEnabled());
            assertFalse(result.isSecretChecked(), "未配置 Secret 不应发起密钥校验");
            assertNull(result.getSecretValid());
            assertNull(result.getSuggestion());
        }
    }

    @Test
    @DisplayName("healthcheck 返回 false -> 可达但不健康, 整体失败")
    void test_unhealthyNoSecret_successFalse() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "false");
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), "");

            assertTrue(result.isUrlReachable(), "拿到响应即视为可达");
            assertFalse(result.isDsHealthy());
            assertFalse(result.isSuccess(), "healthcheck 未返回 true 时整体不通过");
            assertSuggestionContains(result, "/healthcheck 未返回 true");
        }
    }

    @Test
    @DisplayName("无 token 命令成功 -> JWT 未启用且不校验 Secret")
    void test_jwtDisabled_failureWithoutCheckingSecret() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            AtomicInteger commandRequests = new AtomicInteger();
            server.enqueue(HEALTHCHECK_PATH, "true");
            server.enqueueHandler(COMMAND_PATH, exchange -> {
                commandRequests.incrementAndGet();
                return "{\"error\":0,\"version\":\"9.0.4.50\"}";
            });
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertFalse(result.isSuccess());
            assertEquals(Boolean.FALSE, result.getJwtEnabled());
            assertFalse(result.isSecretChecked());
            assertNull(result.getSecretValid());
            assertEquals("9.0.4.50", result.getVersion());
            assertEquals(1, commandRequests.get(), "JWT 未启用时不应继续发送带 Secret 的请求");
            assertSuggestionContains(result, "JWT_ENABLED=true");
        }
    }

    @ParameterizedTest(name = "命令返回 {0} -> 密钥校验失败")
    @CsvSource(delimiter = '|', value = {
            "{\"error\":7}|服务器时间不一致|校准两台服务器的时间",
            "{\"error\":5}|OnlyOffice 返回了异常结果|OnlyOffice 返回 error=5"
    })
    @DisplayName("JWT 已启用 + 命令返回 error 7（token 过期）或未知 error -> 密钥校验失败")
    void test_commandErrorResponse_secretInvalid(String commandResponse, String expectedMessage,
                                                 String expectedSuggestion) throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "true");
            enqueueJwtRequiredThenResponse(server, commandResponse);
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertFalse(result.isSuccess());
            assertEquals(Boolean.TRUE, result.getJwtEnabled());
            assertTrue(result.isSecretChecked());
            assertEquals(Boolean.FALSE, result.getSecretValid());
            assertEquals(expectedMessage, result.getMessage());
            assertSuggestionContains(result, expectedSuggestion);
        }
    }

    @Test
    @DisplayName("JWT 探针返回未知 error -> JWT 状态无法确定")
    void test_jwtProbeUnknownError_statusUnknown() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, "true");
            server.enqueueJson(COMMAND_PATH, "{\"error\":5}");
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertFalse(result.isSuccess());
            assertNull(result.getJwtEnabled());
            assertFalse(result.isSecretChecked());
            assertNull(result.getSecretValid());
            assertSuggestionContains(result, "error=5");
        }
    }

    @Test
    @DisplayName("地址不可达 -> urlReachable=false, 整体失败")
    void test_unreachable_serverDown() throws Exception {
        String url;
        try (TestHttpServer server = new TestHttpServer()) {
            server.start();
            url = server.url("");
        }
        // 服务器已关闭，端口不再监听 -> 连接被拒

        OnlyOfficeConfigTestResult result = service.test(url, "secret");

        assertFalse(result.isUrlReachable(), "连接被拒应判定不可达");
        assertFalse(result.isSuccess());
        assertFalse(result.isSecretChecked(), "地址不可达不应继续密钥校验");
        assertSuggestionContains(result, "原因：");
    }

    @Test
    @DisplayName("healthcheck 与密钥检测都返回 404 -> 只给一条地址建议")
    void test_notOnlyOfficeWithSecret_singleSuggestion() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueue(HEALTHCHECK_PATH, 404, "not found", "text/plain");
            server.enqueue(COMMAND_PATH, 404, "not found", "text/plain");
            server.start();

            OnlyOfficeConfigTestResult result = service.test(server.url(""), SERVER_SECRET);

            assertEquals("该地址可能不是 OnlyOffice", result.getMessage());
            assertSuggestionContains(result, "根路径");
            assertEquals(result.getSuggestion().indexOf("根路径"), result.getSuggestion().lastIndexOf("根路径"),
                    "相同的处理建议不应重复出现");
        }
    }

    @Test
    @DisplayName("地址为空或非法 -> 不可达")
    void test_invalidUrl_unreachable() {
        OnlyOfficeConfigTestResult empty = service.test("", "secret");
        assertFalse(empty.isUrlReachable());
        assertFalse(empty.isSuccess());
        assertEquals("服务地址为空", empty.getMessage());
        assertSuggestionContains(empty, "http://");

        OnlyOfficeConfigTestResult notUrl = service.test("not-a-valid-url", "secret");
        assertFalse(notUrl.isUrlReachable());
        assertFalse(notUrl.isSuccess());
        assertEquals("服务地址格式不正确", notUrl.getMessage());
    }

    /**
     * 注册「无 token 返回 error 6，带 token 返回指定结果」的 CommandService 处理器。
     *
     * @param   server
     *          测试 HTTP 服务器
     *
     * @param   tokenResponse
     *          带 token 请求的响应体
     */
    private void enqueueJwtRequiredThenResponse(TestHttpServer server, String tokenResponse) {
        server.enqueueHandler(COMMAND_PATH, exchange -> {
            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                ObjectNode node = JsonUtil.parseObjectNode(body);
                return node.hasNonNull("token") ? tokenResponse : "{\"error\":6}";
            } catch (Exception e) {
                return "{\"error\":3}";
            }
        });
    }

    private void assertSuggestionContains(OnlyOfficeConfigTestResult result, String expected) {
        assertNotNull(result.getSuggestion(), "应给出处理建议");
        assertTrue(result.getSuggestion().contains(expected),
                () -> "处理建议应包含「" + expected + "」，实际为：" + result.getSuggestion());
    }

}