package im.zhaojun.zfile.module.storage.controller.helper;

import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.model.result.Open115AuthDeviceCodeResult;
import im.zhaojun.zfile.module.storage.model.result.Open115GetStatusResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("115 授权辅助接口")
class Open115HelperControllerTest {

    private static final String AUTH_DEVICE_CODE = "https://passportapi.115.com/open/authDeviceCode";

    private static final String QR_STATUS = "https://qrcodeapi.115.com/get/status/";

    private static final String DEVICE_CODE_TO_TOKEN = "https://passportapi.115.com/open/deviceCodeToToken";

    @Mock
    private NetworkProxyService networkProxyService;

    private ScriptedHttpBackend backend;

    private RestClientSupportTestHook.Restore restore;

    private Open115HelperController controller;

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManagerApplyingCustomizers());
        controller = new Open115HelperController(networkProxyService);
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    private static Open115AuthDeviceCodeResult pending(Integer proxyId) {
        Open115AuthDeviceCodeResult input = new Open115AuthDeviceCodeResult();
        input.setUid("uid-1");
        input.setTime(1700000000);
        input.setSign("sign-1");
        input.setCodeVerifier("verifier-1");
        input.setProxyId(proxyId);
        return input;
    }

    private static String md5Base64(String text) throws Exception {
        return Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("获取二维码: 发送 md5 挑战码并返回设备码数据与本次生成的校验串")
    void generateQrCode_sendsMd5ChallengeAndReturnsVerifier() throws Exception {
        ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("127.0.0.1").port(1080).build();
        when(networkProxyService.resolveProxyConfig(7)).thenReturn(proxy);
        backend.on("POST", AUTH_DEVICE_CODE,
                "{\"state\":1,\"data\":{\"uid\":\"u1\",\"time\":1700000001,\"sign\":\"s1\",\"qrcode\":\"https://qr/img\"}}");

        Open115AuthDeviceCodeResult result = controller.generateQrCode("app-9", 7).getData();

        Recorded sent = backend.requestsTo(AUTH_DEVICE_CODE).getFirst();
        assertEquals("app-9", sent.form("client_id"));
        assertEquals("md5", sent.form("code_challenge_method"));
        assertEquals(128, result.getCodeVerifier().length());
        assertEquals(md5Base64(result.getCodeVerifier()), sent.form("code_challenge"));
        assertEquals("u1", result.getUid());
        assertEquals(1700000001, result.getTime());
        assertEquals("s1", result.getSign());
        assertEquals("https://qr/img", result.getQrcode());
        assertSame(proxy, backend.profiles().getFirst().getProxyConfig());
    }

    @Test
    @DisplayName("获取二维码: 每次调用生成不同的校验串")
    void generateQrCode_verifierDiffersPerCall() {
        backend.on("POST", AUTH_DEVICE_CODE, "{\"state\":1,\"data\":{\"uid\":\"u1\"}}");

        String first = controller.generateQrCode("a", null).getData().getCodeVerifier();
        String second = controller.generateQrCode("a", null).getData().getCodeVerifier();

        assertTrue(!first.equals(second));
    }

    @Test
    @DisplayName("获取二维码: 接口返回 state=0 时以其 error 文案抛出系统异常")
    void generateQrCode_stateZero_throwsWithRemoteError() {
        backend.on("POST", AUTH_DEVICE_CODE, "{\"state\":0,\"error\":\"client_id invalid\"}");

        SystemException e = assertThrows(SystemException.class, () -> controller.generateQrCode("bad", null));

        assertEquals("client_id invalid", e.getMessage());
    }

    @Test
    @DisplayName("获取二维码: 响应不是 JSON 对象时抛出异常而不返回数据")
    void generateQrCode_nonJsonBody_throws() {
        backend.on("POST", AUTH_DEVICE_CODE, "<html>gateway</html>");

        assertThrows(RuntimeException.class, () -> controller.generateQrCode("a", null));
    }

    @Test
    @DisplayName("二维码状态: state=0 返回 error 状态及远端文案，且不换取令牌")
    void qrCodeStatus_stateZero_returnsError() {
        backend.on("GET", QR_STATUS, "{\"state\":0,\"error\":\"expired\"}");

        Open115GetStatusResult result = controller.getQrCodeStatus(pending(null)).getData();

        assertEquals("error", result.getStatus());
        assertEquals("expired", result.getMsg());
        assertTrue(backend.requestsTo(DEVICE_CODE_TO_TOKEN).isEmpty());
    }

    @Test
    @DisplayName("二维码状态: data 不含 status 时为 waiting")
    void qrCodeStatus_noStatus_returnsWaiting() {
        backend.on("GET", QR_STATUS, "{\"state\":1,\"data\":{}}");

        Open115GetStatusResult result = controller.getQrCodeStatus(pending(null)).getData();

        assertEquals("waiting", result.getStatus());
        assertTrue(backend.requestsTo(DEVICE_CODE_TO_TOKEN).isEmpty());
    }

    @Test
    @DisplayName("二维码状态: status=1 为 scanning 并带回提示文案")
    void qrCodeStatus_statusOne_returnsScanning() {
        backend.on("GET", QR_STATUS, "{\"state\":1,\"data\":{\"status\":1,\"msg\":\"scanned\"}}");

        Open115GetStatusResult result = controller.getQrCodeStatus(pending(null)).getData();

        assertEquals("scanning", result.getStatus());
        assertEquals("scanned", result.getMsg());
        assertTrue(backend.requestsTo(DEVICE_CODE_TO_TOKEN).isEmpty());
    }

    @Test
    @DisplayName("二维码状态: 轮询请求携带 uid/time/sign，读超时为零且使用所选代理")
    void qrCodeStatus_pollRequestShape() {
        ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("10.0.0.1").port(3128).build();
        when(networkProxyService.resolveProxyConfig(3)).thenReturn(proxy);
        backend.on("GET", QR_STATUS, "{\"state\":1,\"data\":{}}");

        controller.getQrCodeStatus(pending(3));

        Recorded poll = backend.requestsTo(QR_STATUS).getFirst();
        assertEquals("uid-1", poll.query("uid"));
        assertEquals("1700000000", poll.query("time"));
        assertEquals("sign-1", poll.query("sign"));
        assertEquals(Duration.ZERO, backend.profiles().getFirst().getReadTimeout());
        assertSame(proxy, backend.profiles().getFirst().getProxyConfig());
    }

    @Test
    @DisplayName("二维码状态: 授权确认后用 uid 与校验串换取令牌，过期时间为当前秒数加 expires_in")
    void qrCodeStatus_confirmed_exchangesToken() {
        ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("10.0.0.2").port(8080).build();
        when(networkProxyService.resolveProxyConfig(4)).thenReturn(proxy);
        backend.on("GET", QR_STATUS, "{\"state\":1,\"data\":{\"status\":2}}");
        backend.on("POST", DEVICE_CODE_TO_TOKEN,
                "{\"state\":1,\"data\":{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":7200}}");

        int before = (int) (System.currentTimeMillis() / 1000);
        Open115GetStatusResult result = controller.getQrCodeStatus(pending(4)).getData();
        int after = (int) (System.currentTimeMillis() / 1000);

        assertEquals("success", result.getStatus());
        assertEquals("at", result.getAccessToken());
        assertEquals("rt", result.getRefreshToken());
        assertTrue(result.getExpiredAt() >= before + 7200 && result.getExpiredAt() <= after + 7200);
        Recorded exchange = backend.requestsTo(DEVICE_CODE_TO_TOKEN).getFirst();
        assertEquals("uid-1", exchange.form("uid"));
        assertEquals("verifier-1", exchange.form("code_verifier"));
        assertSame(proxy, backend.profiles().get(1).getProxyConfig());
    }

    @Test
    @DisplayName("二维码状态: 未指定代理时不使用代理出站")
    void qrCodeStatus_withoutProxyId_usesNoProxy() {
        when(networkProxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
        backend.on("GET", QR_STATUS, "{\"state\":0,\"error\":\"x\"}");

        controller.getQrCodeStatus(pending(null));

        verify(networkProxyService).resolveProxyConfig(null);
        assertTrue(!backend.profiles().getFirst().getProxyConfig().isEnabled());
    }

    @Test
    @DisplayName("二维码状态: 换取令牌接口返回失败时以远端错误文案抛出系统异常")
    void qrCodeStatus_tokenExchangeRejected_throwsWithRemoteError() {
        backend.on("GET", QR_STATUS, "{\"state\":1,\"data\":{\"status\":2}}");
        backend.on("POST", DEVICE_CODE_TO_TOKEN, "{\"state\":0,\"error\":\"code_verifier mismatch\"}");

        SystemException e = assertThrows(SystemException.class, () -> controller.getQrCodeStatus(pending(null)));

        assertEquals("code_verifier mismatch", e.getMessage());
    }

}