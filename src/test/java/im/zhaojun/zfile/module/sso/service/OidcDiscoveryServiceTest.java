package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.sso.model.response.OidcDiscoveryResponse;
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
import org.springframework.web.client.ResourceAccessException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OIDC Discovery 文档读取测试")
class OidcDiscoveryServiceTest {

    private static final String DISCOVERY_URL = "http://192.168.1.10/.well-known/openid-configuration";

    private static final String GENERAL_FAILURE_MESSAGE = "OIDC Discovery 文档获取失败";

    @Mock
    private SsoOAuthClient ssoOAuthClient;

    private OidcDiscoveryService service;

    @BeforeEach
    void setUp() {
        service = new OidcDiscoveryService(ssoOAuthClient);
    }

    @Nested
    @DisplayName("文档解析")
    class ParseTest {

        @Test
        @DisplayName("管理员配置的内网地址文档完整时解析成功")
        void discover_validDocument_shouldParse() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL)).thenReturn(ResponseEntity.ok("""
                    {
                      "issuer": "https://issuer.example.com",
                      "authorization_endpoint": "https://issuer.example.com/auth",
                      "token_endpoint": "https://issuer.example.com/token",
                      "jwks_uri": "https://issuer.example.com/jwks",
                      "userinfo_endpoint": "https://issuer.example.com/userinfo"
                    }
                    """));

            OidcDiscoveryResponse response = service.discover(DISCOVERY_URL);

            assertEquals("https://issuer.example.com", response.issuer());
            assertEquals("https://issuer.example.com/auth", response.authorizationEndpoint());
            assertEquals("https://issuer.example.com/token", response.tokenEndpoint());
            assertEquals("https://issuer.example.com/jwks", response.jwksUri());
            assertEquals("https://issuer.example.com/userinfo", response.userInfoEndpoint());
        }

        @Test
        @DisplayName("缺少 userinfo_endpoint 时解析成功且字段为空")
        void discover_withoutUserInfo_shouldParse() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL)).thenReturn(ResponseEntity.ok("""
                    {
                      "issuer": "https://issuer.example.com",
                      "authorization_endpoint": "https://issuer.example.com/auth",
                      "token_endpoint": "https://issuer.example.com/token",
                      "jwks_uri": "https://issuer.example.com/jwks"
                    }
                    """));

            OidcDiscoveryResponse response = service.discover(DISCOVERY_URL);

            assertNull(response.userInfoEndpoint());
        }

        @Test
        @DisplayName("文档缺少必要字段时提示字段名")
        void discover_missingField_shouldReject() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL))
                    .thenReturn(ResponseEntity.ok("{\"authorization_endpoint\":\"https://a/b\"}"));

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals("OIDC Discovery 文档缺少字段: issuer", ex.getMessage());
        }

        @Test
        @DisplayName("文档非 JSON 时提示格式无效")
        void discover_invalidJson_shouldReject() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL))
                    .thenReturn(ResponseEntity.ok("<html>not json</html>"));

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals("OIDC Discovery 文档格式无效", ex.getMessage());
        }

    }

    @Nested
    @DisplayName("错误泛化")
    class ErrorGeneralizationTest {

        @Test
        @DisplayName("上游返回 4xx 时报第三方服务失败，返回泛化文案且不包含上游响应体，保留原始异常")
        void discover_upstream4xx_shouldReturnGeneralizedMessage() {
            byte[] upstreamBody = "{\"error\":\"internal-secret-token\"}".getBytes(StandardCharsets.UTF_8);
            HttpClientErrorException upstreamError = HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found",
                    HttpHeaders.EMPTY, upstreamBody, StandardCharsets.UTF_8);
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL)).thenThrow(upstreamError);

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), ex.getCode());
            assertSame(upstreamError, ex.getCause());
            assertEquals(GENERAL_FAILURE_MESSAGE, ex.getMessage());
        }

        @Test
        @DisplayName("连接被拒绝时返回泛化文案且不包含连接详情")
        void discover_connectionRefused_shouldReturnGeneralizedMessage() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL))
                    .thenThrow(new ResourceAccessException("Connection refused: /10.11.12.13:8080"));

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals(GENERAL_FAILURE_MESSAGE, ex.getMessage());
        }

        @Test
        @DisplayName("上游返回空响应时返回泛化文案")
        void discover_emptyBody_shouldReturnGeneralizedMessage() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL))
                    .thenReturn(ResponseEntity.ok(""));

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals(GENERAL_FAILURE_MESSAGE, ex.getMessage());
        }

        @Test
        @DisplayName("HTTP 客户端的业务异常保留原始错误码和文案")
        void discover_clientBusinessException_shouldKeepCodeAndMessage() {
            when(ssoOAuthClient.requestDocument(DISCOVERY_URL))
                    .thenThrow(new BizException(ErrorCode.BIZ_BAD_REQUEST,
                            "SSO 端点格式无效"));

            BizException ex = assertThrows(BizException.class, () -> service.discover(DISCOVERY_URL));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
            assertEquals("SSO 端点格式无效", ex.getMessage());
        }

    }

}