package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.identity.SsoTokenResponse;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OAuth2 外部身份认证测试")
class OAuth2IdentityServiceTest {

    @Mock
    private SsoTokenExchangeService tokenExchangeService;

    @Mock
    private SsoOAuthClient ssoOAuthClient;

    private OAuth2IdentityService service;

    private SsoConfig config;

    private SsoAuthorizationTransaction transaction;

    @BeforeEach
    void setUp() {
        service = new OAuth2IdentityService(
                tokenExchangeService, ssoOAuthClient, new ExternalIdentityFieldExtractor());
        config = new SsoConfig();
        config.setId(1);
        config.setProvider("github");
        config.setProtocolType(SsoProtocolType.OAUTH2);
        config.setSubjectField("id");
        config.setUserInfoUrl("https://api.example.com/user");
        config.setUsernameField("login");
        config.setEmailField("email");
        transaction = new SsoAuthorizationTransaction("state", 1, "github", null,
                null, "verifier", null, Instant.parse("2026-07-10T00:05:00Z"));
        when(tokenExchangeService.exchange(config, transaction, "code", "https://zfile/callback"))
                .thenReturn(new SsoTokenResponse("access-token", null));
    }

    @Nested
    @DisplayName("subject 提取")
    class SubjectTest {

        @Test
        @DisplayName("数值不可变 ID 可作为 subject")
        void authenticate_numericSubject_shouldNormalizeIdentity() {
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token"))
                    .thenReturn(ResponseEntity.ok("{\"id\":12345,\"login\":\"admin\",\"email\":\"admin@example.com\"}"));

            ExternalIdentity identity = service.authenticate(config, transaction, "code", "https://zfile/callback");

            assertEquals("12345", identity.subject());
            assertEquals("admin", identity.externalUsername());
        }

        @Test
        @DisplayName("对象 subject 拒绝")
        void authenticate_objectSubject_shouldReject() {
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token"))
                    .thenReturn(ResponseEntity.ok("{\"id\":{\"value\":12345}}"));

            assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));
        }

    }

    @Nested
    @DisplayName("UserInfo 错误响应")
    class UserInfoErrorResponseTest {

        @Test
        @DisplayName("UserInfo 返回 4xx 时提示状态码并保留原始异常")
        void authenticate_userInfoClientError_shouldReportStatusWithCause() {
            HttpClientErrorException upstreamError = HttpClientErrorException.create(HttpStatus.UNAUTHORIZED,
                    "Unauthorized", HttpHeaders.EMPTY, "{\"message\":\"Bad credentials\"}".getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8);
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token")).thenThrow(upstreamError);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));

            assertEquals("从单点登录服务商获取用户信息失败: 401, 请检查配置", ex.getMessage());
            assertSame(upstreamError, ex.getCause());
        }

    }

}