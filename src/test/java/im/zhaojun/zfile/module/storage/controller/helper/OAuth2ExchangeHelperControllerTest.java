package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import im.zhaojun.zfile.module.storage.model.request.OAuth2ExchangeRequest;
import im.zhaojun.zfile.module.storage.model.result.OAuth2ExchangeResult;
import im.zhaojun.zfile.module.storage.oauth2.service.BaiduNetdiskOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.GoogleDriveOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.OAuth2AuthorizationSessionService;
import im.zhaojun.zfile.module.storage.oauth2.service.OAuth2AuthorizationSessionService.AuthorizationCode;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveChinaOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link OAuth2ExchangeHelperController} 控制器测试, 验证授权会话中的 client 凭据与
 * {@code proxyId -> resolveProxyConfig} 解析出的 ProxyConfig 一并传入 getTokenByCode。
 *
 * @author zhaojun
 */
@DisplayName("OAuth2ExchangeHelperController 控制器测试")
class OAuth2ExchangeHelperControllerTest {

    private static final String CALLBACK_URL = "http://localhost:18998/gd/callback?code=auth-code-123&state=s";

    private OAuth2ExchangeHelperController controller;

    private NetworkProxyService networkProxyService;

    private GoogleDriveOAuth2ServiceImpl googleDriveOAuth2Service;

    private OAuth2AuthorizationSessionService authorizationSessionService;

    private StpLogic originalStpLogic;

    @BeforeEach
    void setUp() {
        networkProxyService = mock(NetworkProxyService.class);
        googleDriveOAuth2Service = mock(GoogleDriveOAuth2ServiceImpl.class);
        authorizationSessionService = mock(OAuth2AuthorizationSessionService.class);
        controller = new OAuth2ExchangeHelperController(mock(OneDriveOAuth2ServiceImpl.class),
                mock(OneDriveChinaOAuth2ServiceImpl.class), googleDriveOAuth2Service,
                mock(BaiduNetdiskOAuth2ServiceImpl.class), networkProxyService, authorizationSessionService);
        originalStpLogic = StpUtil.getStpLogic();
        StpUtil.setStpLogic(new StpLogic(StpUtil.TYPE) {

            @Override
            public String getLoginIdAsString() {
                return "1";
            }

        });
        when(authorizationSessionService.consume("s", "google-drive", "1", CALLBACK_URL))
                .thenReturn(new AuthorizationCode("auth-code-123", "cid", "secret", "redirect"));
    }

    // 替换了 Sa-Token 全局 StpLogic，须还原以免影响同一 JVM 中的其他测试。
    @AfterEach
    void restoreStpLogic() {
        StpUtil.setStpLogic(originalStpLogic);
    }

    @ParameterizedTest(name = "proxyId={0}")
    @NullSource
    @ValueSource(ints = 7)
    @DisplayName("按请求的 proxyId 解析代理，并用授权会话中的凭据换取令牌")
    void exchange_resolvesProxyAndExchangesSessionCredentials(Integer proxyId) {
        ProxyConfig resolvedProxy = ProxyConfig.of("HTTP", "10.0.0.1", 8080, "u", "p");
        when(networkProxyService.resolveProxyConfig(proxyId)).thenReturn(resolvedProxy);
        when(googleDriveOAuth2Service.getTokenByCode(any(), any(), any(), any(), any()))
                .thenReturn(OAuth2TokenDTO.success("cid", "secret", "redirect", "at", "rt", "{}", 100));

        AjaxJson<OAuth2ExchangeResult> result = controller.exchange(request(proxyId));

        ArgumentCaptor<ProxyConfig> proxyCaptor = ArgumentCaptor.forClass(ProxyConfig.class);
        verify(googleDriveOAuth2Service).getTokenByCode(eq("auth-code-123"), eq("cid"), eq("secret"),
                eq("redirect"), proxyCaptor.capture());
        assertSame(resolvedProxy, proxyCaptor.getValue());
        assertEquals("at", result.getData().getAccessToken());
        assertEquals("rt", result.getData().getRefreshToken());
    }

    private static OAuth2ExchangeRequest request(Integer proxyId) {
        OAuth2ExchangeRequest request = new OAuth2ExchangeRequest();
        request.setType("google-drive");
        request.setCallbackUrl(CALLBACK_URL);
        request.setState("s");
        request.setProxyId(proxyId);
        return request;
    }

}