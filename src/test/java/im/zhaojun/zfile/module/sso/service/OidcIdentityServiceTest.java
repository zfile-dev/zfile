package im.zhaojun.zfile.module.sso.service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import im.zhaojun.zfile.core.exception.ErrorCode;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OIDC 外部身份认证测试")
class OidcIdentityServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-10T00:00:00Z");

    @Mock
    private SsoTokenExchangeService tokenExchangeService;

    @Mock
    private SsoOAuthClient ssoOAuthClient;

    private RSAKey rsaKey;

    private OidcIdentityService service;

    private SsoConfig config;

    private SsoAuthorizationTransaction transaction;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey(keyPair.getPrivate())
                .keyID("kid-1")
                .algorithm(JWSAlgorithm.RS256)
                .build();
        service = new OidcIdentityService(tokenExchangeService, ssoOAuthClient,
                new ExternalIdentityFieldExtractor(), Clock.fixed(NOW, ZoneOffset.UTC));
        config = new SsoConfig();
        config.setId(1);
        config.setProvider("oidc");
        config.setProtocolType(SsoProtocolType.OIDC);
        config.setIssuer("https://issuer.example.com");
        config.setClientId("client-id");
        config.setJwksUrl("http://192.168.1.10/jwks");
        config.setUserInfoUrl("https://issuer.example.com/userinfo");
        transaction = new SsoAuthorizationTransaction("state", 1, "oidc", null,
                null, "verifier", "nonce-1", NOW.plusSeconds(300));
    }

    private void stubJwks() {
        when(ssoOAuthClient.requestDocument(config.getJwksUrl()))
                .thenReturn(ResponseEntity.ok(new JWKSet(rsaKey.toPublicJWK()).toString()));
    }

    @Nested
    @DisplayName("ID Token 校验")
    class IdTokenValidationTest {

        @Test
        @DisplayName("内网 JWKS 验签通过且 iss sub aud nonce 合法时生成外部身份")
        void authenticate_validToken_shouldReturnIdentity() throws Exception {
            stubJwks();
            mockToken(createIdToken(config.getIssuer(), List.of(config.getClientId()), "nonce-1"));
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token"))
                    .thenReturn(ResponseEntity.ok("{\"sub\":\"subject-1\",\"name\":\"Demo\"}"));

            ExternalIdentity identity = service.authenticate(config, transaction, "code", "https://zfile/callback");

            assertEquals("subject-1", identity.subject());
            assertEquals(config.getIssuer(), identity.issuer());
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @CsvSource({
                "Issuer 不一致, https://evil.example.com, client-id, nonce-1",
                "Audience 不包含 Client ID, https://issuer.example.com, other-client, nonce-1",
                "Nonce 不一致, https://issuer.example.com, client-id, other-nonce"
        })
        @DisplayName("ID Token 的 iss、aud 或 nonce 不匹配时按第三方身份无效拒绝")
        void authenticate_claimMismatch_shouldReject(String name, String issuer, String audience, String nonce)
                throws Exception {
            stubJwks();
            mockToken(createIdToken(issuer, List.of(audience), nonce));

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));

            assertEquals(ErrorCode.BIZ_SSO_IDENTITY_INVALID.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("UserInfo sub 与 ID Token 不一致拒绝")
        void authenticate_userInfoSubjectMismatch_shouldReject() throws Exception {
            stubJwks();
            mockToken(createIdToken(config.getIssuer(), List.of(config.getClientId()), "nonce-1"));
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token"))
                    .thenReturn(ResponseEntity.ok("{\"sub\":\"other-subject\"}"));

            assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));
        }

    }

    @Nested
    @DisplayName("上游错误响应")
    class UpstreamErrorResponseTest {

        @Test
        @DisplayName("JWK Set 返回 5xx 时报第三方服务失败并保留原始异常")
        void authenticate_jwksServerError_shouldRejectWithCause() throws Exception {
            mockToken(createIdToken(config.getIssuer(), List.of(config.getClientId()), "nonce-1"));
            RestClientResponseException upstreamError = HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE,
                    "Service Unavailable", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
            doThrow(upstreamError).when(ssoOAuthClient).requestDocument(config.getJwksUrl());

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), ex.getCode());
            assertEquals("获取 OIDC JWK Set 失败: 503, 请检查配置", ex.getMessage());
            assertSame(upstreamError, ex.getCause());
        }

        @Test
        @DisplayName("UserInfo 返回 4xx 时报第三方服务失败并保留原始异常")
        void authenticate_userInfoClientError_shouldRejectWithCause() throws Exception {
            stubJwks();
            mockToken(createIdToken(config.getIssuer(), List.of(config.getClientId()), "nonce-1"));
            RestClientResponseException upstreamError = HttpClientErrorException.create(HttpStatus.UNAUTHORIZED,
                    "Unauthorized", HttpHeaders.EMPTY, "{\"error\":\"invalid_token\"}".getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8);
            when(ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), "access-token")).thenThrow(upstreamError);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> service.authenticate(config, transaction, "code", "https://zfile/callback"));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), ex.getCode());
            assertEquals("从单点登录服务商获取用户信息失败: 401, 请检查配置", ex.getMessage());
            assertSame(upstreamError, ex.getCause());
        }

    }

    private void mockToken(String idToken) {
        when(tokenExchangeService.exchange(config, transaction, "code", "https://zfile/callback"))
                .thenReturn(new SsoTokenResponse("access-token", idToken));
    }

    private String createIdToken(String issuer, List<String> audience, String nonce) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject("subject-1")
                .audience(audience)
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(300)))
                .claim("nonce", nonce)
                .build();
        SignedJWT jwt = new SignedJWT(
                new com.nimbusds.jose.JWSHeader.Builder(JWSAlgorithm.RS256).keyID("kid-1").build(),
                claims);
        jwt.sign(new RSASSASigner(rsaKey));
        return jwt.serialize();
    }

}