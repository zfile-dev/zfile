package im.zhaojun.zfile.module.storage.oauth2.service;

import cn.hutool.core.codec.Base64;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("IOAuth2Service 共用授权码处理")
class IOAuth2ServiceTest {

    private static final String CLIENT_ID = "client";

    private static final String CLIENT_SECRET = "secret";

    private static final String REDIRECT_URI = "https://zfile.example/callback";

    private final TestOAuth2Service service = new TestOAuth2Service();

    @Nested
    @DisplayName("授权码换取令牌")
    class ExchangeToken {

        @Test
        @DisplayName("令牌端点返回 4xx 时返回失败结果并保留响应体")
        void exchangeToken_clientError_returnsFailureWithResponseBody() {
            String errorBody = "{\"error\":\"invalid_grant\",\"error_description\":\"AADSTS65001: consent required\"}";

            OAuth2TokenDTO token = service.exchangeToken(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI, () -> {
                throw HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", HttpHeaders.EMPTY,
                        errorBody.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            });

            assertFalse(token.isSuccess());
            assertEquals(errorBody, token.getBody());
            assertEquals(CLIENT_ID, token.getClientId());
            assertEquals(REDIRECT_URI, token.getRedirectUri());
        }

        @Test
        @DisplayName("令牌端点返回 200 以外的非错误状态时返回失败结果并保留响应体")
        void exchangeToken_nonOkStatus_returnsFailureWithResponseBody() {
            OAuth2TokenDTO token = service.exchangeToken(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI,
                    () -> ResponseEntity.status(HttpStatus.FOUND).body("moved"));

            assertFalse(token.isSuccess());
            assertEquals("moved", token.getBody());
        }

        @Test
        @DisplayName("令牌端点返回 200 时解析令牌，并按 expires_in 计算到期时间戳")
        void exchangeToken_ok_parsesTokens() {
            String body = "{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":3600}";

            long before = System.currentTimeMillis() / 1000;
            OAuth2TokenDTO token = service.exchangeToken(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI, () -> ResponseEntity.ok(body));
            long after = System.currentTimeMillis() / 1000;

            assertTrue(token.isSuccess());
            assertEquals("at", token.getAccessToken());
            assertEquals("rt", token.getRefreshToken());
            assertEquals(body, token.getBody());
            assertTrue(token.getExpiredAt() >= before + 3600 && token.getExpiredAt() <= after + 3600);
        }

        @Test
        @DisplayName("成功响应未返回 refresh_token 与 expires_in 时结果中对应字段为空")
        void exchangeToken_okWithoutOptionalFields_leavesFieldsNull() {
            OAuth2TokenDTO token = service.exchangeToken(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI,
                    () -> ResponseEntity.ok("{\"access_token\":\"at\"}"));

            assertTrue(token.isSuccess());
            assertNull(token.getRefreshToken());
            assertNull(token.getExpiredAt());
        }

    }

    @Nested
    @DisplayName("授权回调")
    class TokenByCallback {

        @Test
        @DisplayName("从 state 还原授权时的应用参数，并以不走代理的配置换取令牌")
        void getTokenByCallback_encodedState_restoresClientAndDisablesProxy() {
            String state = IOAuth2Service.encodeState(CLIENT_ID, CLIENT_SECRET, REDIRECT_URI);

            OAuth2TokenDTO token = service.getTokenByCallback("auth-code", state);

            assertSame(service.result, token);
            assertEquals(List.of("auth-code", CLIENT_ID, CLIENT_SECRET, REDIRECT_URI), service.receivedArgs);
            assertFalse(service.receivedProxyConfig.isEnabled());
        }

        static Stream<String> missingOrIncompleteStates() {
            return Stream.of(null, "", Base64.encodeUrlSafe(CLIENT_ID + "::" + CLIENT_SECRET));
        }

        @ParameterizedTest
        @MethodSource("missingOrIncompleteStates")
        @DisplayName("state 为空或拆不出三段时不传应用参数")
        void getTokenByCallback_missingOrIncompleteState_passesNoClient(String state) {
            service.getTokenByCallback("auth-code", state);

            assertEquals(Arrays.asList("auth-code", null, null, null), service.receivedArgs);
            assertFalse(service.receivedProxyConfig.isEnabled());
        }

    }

    /**
     * 实现接口的抽象方法：getTokenByCode 记录收到的参数并返回固定结果，用于验证默认方法的调用。
     */
    private static class TestOAuth2Service implements IOAuth2Service {

        private final OAuth2TokenDTO result = OAuth2TokenDTO.fail(null, null, null, "recorded");

        private List<String> receivedArgs;

        private ProxyConfig receivedProxyConfig;

        @Override
        public String generateAuthorizationUrl(String clientId, String clientSecret, String redirectUri) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OAuth2TokenDTO getTokenByCode(String code, String clientId, String clientSecret, String redirectUri,
                                             ProxyConfig proxyConfig) {
            receivedArgs = Arrays.asList(code, clientId, clientSecret, redirectUri);
            receivedProxyConfig = proxyConfig;
            return result;
        }

    }

}