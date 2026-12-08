package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SSO 授权码交换测试")
class SsoTokenExchangeServiceTest {

    @Mock
    private SsoOAuthClient ssoOAuthClient;

    @Test
    @DisplayName("Token 端点返回 4xx 时提示状态码并保留原始异常")
    void exchange_tokenEndpointClientError_shouldReportStatusWithCause() {
        SsoConfig config = new SsoConfig();
        config.setProvider("github");
        config.setClientId("client-id");
        config.setClientSecret("client-secret");
        config.setTokenUrl("https://sso.example.com/token");
        SsoAuthorizationTransaction transaction = new SsoAuthorizationTransaction("state", 1, "github", null,
                null, "verifier", null, Instant.parse("2026-07-10T00:05:00Z"));
        HttpClientErrorException upstreamError = HttpClientErrorException.create(HttpStatus.BAD_REQUEST,
                "Bad Request", HttpHeaders.EMPTY, "{\"error\":\"invalid_grant\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        when(ssoOAuthClient.requestToken(eq(config.getTokenUrl()), anyMap())).thenThrow(upstreamError);
        SsoTokenExchangeService service = new SsoTokenExchangeService(ssoOAuthClient);

        ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                () -> service.exchange(config, transaction, "code", "https://zfile/callback"));

        assertEquals("单点登录失败: 400, 请检查配置", ex.getMessage());
        assertSame(upstreamError, ex.getCause());
    }

}