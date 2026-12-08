package im.zhaojun.zfile.module.storage.controller.helper;

import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.model.request.BaiduNetdiskDeviceTokenRequest;
import im.zhaojun.zfile.module.storage.model.result.BaiduNetdiskDeviceCodeResult;
import im.zhaojun.zfile.module.storage.model.result.BaiduNetdiskTokenStatusResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("百度网盘设备码授权辅助接口")
class BaiduNetdiskHelperControllerTest {

    private static final String DEVICE_CODE = "https://openapi.baidu.com/oauth/2.0/device/code";

    private static final String TOKEN = "https://openapi.baidu.com/oauth/2.0/token";

    @Mock
    private NetworkProxyService networkProxyService;

    private ScriptedHttpBackend backend;

    private RestClientSupportTestHook.Restore restore;

    private BaiduNetdiskHelperController controller;

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManagerApplyingCustomizers());
        controller = new BaiduNetdiskHelperController(networkProxyService);
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    private static BaiduNetdiskDeviceTokenRequest tokenRequest() {
        BaiduNetdiskDeviceTokenRequest request = new BaiduNetdiskDeviceTokenRequest();
        request.setAppKey("ak");
        request.setSecretKey("sk");
        request.setDeviceCode("dc");
        return request;
    }

    @Test
    @DisplayName("设备码: 请求携带 client_id、固定 scope 与客户端 UA，并映射全部响应字段")
    void deviceCode_requestShapeAndMapping() {
        ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("10.1.1.1").port(1080).build();
        when(networkProxyService.resolveProxyConfig(2)).thenReturn(proxy);
        backend.on("GET", DEVICE_CODE, "{\"device_code\":\"d1\",\"user_code\":\"u1\",\"verification_url\":\"https://v\","
                + "\"qrcode_url\":\"https://q\",\"expires_in\":600,\"interval\":9}");

        BaiduNetdiskDeviceCodeResult result = controller.getDeviceCode("app-key", 2).getData();

        Recorded sent = backend.requestsTo(DEVICE_CODE).getFirst();
        assertEquals("device_code", sent.query("response_type"));
        assertEquals("app-key", sent.query("client_id"));
        assertEquals("basic,netdisk", sent.query("scope"));
        assertEquals(BaiduNetdiskApiSupport.USER_AGENT, sent.headers().getFirst(HttpHeaders.USER_AGENT));
        assertSame(proxy, backend.profiles().getFirst().getProxyConfig());
        assertEquals("d1", result.getDeviceCode());
        assertEquals("u1", result.getUserCode());
        assertEquals("https://v", result.getVerificationUrl());
        assertEquals("https://q", result.getQrcodeUrl());
        assertEquals(600, result.getExpiresIn());
        assertEquals(9, result.getInterval());
    }

    @Test
    @DisplayName("设备码: 响应省略 expires_in 与 interval 时分别取 300 秒与 5 秒")
    void deviceCode_missingTimings_useDefaults() {
        backend.on("GET", DEVICE_CODE, "{\"device_code\":\"d1\"}");

        BaiduNetdiskDeviceCodeResult result = controller.getDeviceCode("k", null).getData();

        assertEquals(300, result.getExpiresIn());
        assertEquals(5, result.getInterval());
        assertNull(result.getUserCode());
        assertNull(result.getQrcodeUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"error\":\"invalid_client\"}", "{\"device_code\":null}"})
    @DisplayName("设备码: 响应没有可用 device_code 时抛出系统异常")
    void deviceCode_withoutDeviceCode_throws(String body) {
        backend.on("GET", DEVICE_CODE, body);

        assertThrows(SystemException.class, () -> controller.getDeviceCode("k", null));
    }

    @Test
    @DisplayName("授权状态: 返回令牌时给出 success，过期时间为当前秒数加 expires_in")
    void deviceCodeStatus_tokenIssued_success() {
        backend.on("GET", TOKEN, "{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":2592000}");

        int before = (int) (System.currentTimeMillis() / 1000);
        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();
        int after = (int) (System.currentTimeMillis() / 1000);

        assertEquals("success", result.getStatus());
        assertEquals("at", result.getAccessToken());
        assertEquals("rt", result.getRefreshToken());
        assertTrue(result.getExpiredAt() >= before + 2592000 && result.getExpiredAt() <= after + 2592000);
        Recorded sent = backend.requestsTo(TOKEN).getFirst();
        assertEquals("device_token", sent.query("grant_type"));
        assertEquals("dc", sent.query("code"));
        assertEquals("ak", sent.query("client_id"));
        assertEquals("sk", sent.query("client_secret"));
        assertEquals(BaiduNetdiskApiSupport.USER_AGENT, sent.headers().getFirst(HttpHeaders.USER_AGENT));
    }

    @Test
    @DisplayName("授权状态: 令牌响应缺少 refresh_token 与 expires_in 时 refreshToken 为空且过期时间为当前秒数")
    void deviceCodeStatus_tokenWithoutOptionalFields() {
        backend.on("GET", TOKEN, "{\"access_token\":\"at\"}");

        int before = (int) (System.currentTimeMillis() / 1000);
        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();
        int after = (int) (System.currentTimeMillis() / 1000);

        assertEquals("success", result.getStatus());
        assertNull(result.getRefreshToken());
        assertTrue(result.getExpiredAt() >= before && result.getExpiredAt() <= after);
    }

    @ParameterizedTest
    @ValueSource(strings = {"authorization_pending", "slow_down", "something_unknown"})
    @DisplayName("授权状态: 用户尚未完成授权的错误体(含非 2xx 状态码)按等待中处理")
    void deviceCodeStatus_pendingErrors_waiting(String error) {
        backend.on("GET", TOKEN, request -> new Reply(400, "{\"error\":\"" + error + "\"}"));

        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();

        assertEquals("waiting", result.getStatus());
        assertNull(result.getAccessToken());
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired_token", "invalid_grant"})
    @DisplayName("授权状态: 设备码过期或失效时返回 error")
    void deviceCodeStatus_expired_error(String error) {
        backend.on("GET", TOKEN, request -> new Reply(400, "{\"error\":\"" + error + "\"}"));

        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();

        assertEquals("error", result.getStatus());
        assertEquals("设备码已过期或失效, 请重新获取二维码", result.getMsg());
    }

    @Test
    @DisplayName("授权状态: 响应体为空时返回解析失败的 error，而不是等待")
    void deviceCodeStatus_emptyBody_error() {
        backend.on("GET", TOKEN, request -> new Reply(200, ""));

        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();

        assertEquals("error", result.getStatus());
        assertEquals("百度网盘授权响应解析失败", result.getMsg());
    }

    @Test
    @DisplayName("授权状态: 响应为非 JSON 文本时返回解析失败的 error")
    void deviceCodeStatus_nonJsonBody_error() {
        backend.on("GET", TOKEN, request -> new Reply(502, "<html>502</html>"));

        BaiduNetdiskTokenStatusResult result = controller.getDeviceCodeStatus(tokenRequest()).getData();

        assertEquals("error", result.getStatus());
        assertEquals("百度网盘授权响应解析失败", result.getMsg());
    }

}