package im.zhaojun.zfile.module.storage.oauth2.service;

import cn.hutool.core.codec.Base64;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("百度网盘 OAuth2 授权码模式")
class BaiduNetdiskOAuth2ServiceImplTest {

    private BaiduNetdiskOAuth2ServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BaiduNetdiskOAuth2ServiceImpl();
        ZFileProperties zFileProperties = new ZFileProperties();
        zFileProperties.getBaiduNetdisk().setRedirectUri("oob");
        ReflectionTestUtils.setField(service, "zFileProperties", zFileProperties);
    }

    @Nested
    @DisplayName("生成授权地址")
    class GenerateAuthorizationUrlTest {

        @Test
        @DisplayName("标准三参数精确拼接 query 且 state 可还原三元组")
        void generateAuthorizationUrl_standard() {
            String redirectUri = "https://zfile.example.com/baidu-netdisk/callback";
            String url = service.generateAuthorizationUrl("ak", "sk", redirectUri);

            String expectedPrefix = "https://openapi.baidu.com/oauth/2.0/authorize?response_type=code&client_id=ak"
                    + "&redirect_uri=https%3A%2F%2Fzfile.example.com%2Fbaidu-netdisk%2Fcallback"
                    + "&scope=basic%2Cnetdisk&state=";
            assertTrue(url.startsWith(expectedPrefix));

            // state 与回调端解码逻辑(Base64.decodeStr + "::" 分隔)对偶, 必须可精确还原 client 三元组
            String state = url.substring(expectedPrefix.length());
            assertEquals("ak::sk::" + redirectUri, Base64.decodeStr(state));
        }

        @Test
        @DisplayName("redirectUri 为空时回退配置默认值 oob")
        void generateAuthorizationUrl_emptyRedirectUri_fallbackToConfig() {
            String url = service.generateAuthorizationUrl("ak", "sk", null);

            assertTrue(url.contains("&redirect_uri=oob&"));
            String state = url.substring(url.indexOf("&state=") + "&state=".length());
            assertEquals("ak::sk::oob", Base64.decodeStr(state));
        }

        @Test
        @DisplayName("AppKey 为空且无内置默认凭据时抛出请求参数异常")
        void generateAuthorizationUrl_emptyClientId_shouldThrow() {
            BizException e = assertThrows(BizException.class,
                    () -> service.generateAuthorizationUrl("", "sk", "oob"));
            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), e.getCode());
        }

        @Test
        @DisplayName("SecretKey 为空且无内置默认凭据时抛出请求参数异常")
        void generateAuthorizationUrl_emptyClientSecret_shouldThrow() {
            BizException e = assertThrows(BizException.class,
                    () -> service.generateAuthorizationUrl("ak", null, "oob"));
            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), e.getCode());
        }

        @Test
        @DisplayName("AppKey/SecretKey 为空时回退内置默认应用凭据")
        void generateAuthorizationUrl_emptyCredential_fallbackToBuiltin() {
            // 模拟 application-default.properties 内置的默认应用凭据, 三参数全空时应全部回退
            ZFileProperties zFileProperties = new ZFileProperties();
            zFileProperties.getBaiduNetdisk().setClientId("builtin-ak");
            zFileProperties.getBaiduNetdisk().setClientSecret("builtin-sk");
            zFileProperties.getBaiduNetdisk().setRedirectUri("oob");
            ReflectionTestUtils.setField(service, "zFileProperties", zFileProperties);

            String url = service.generateAuthorizationUrl(null, null, null);

            assertTrue(url.contains("?response_type=code&client_id=builtin-ak"));
            assertTrue(url.contains("&redirect_uri=oob&"));
            String state = url.substring(url.indexOf("&state=") + "&state=".length());
            assertEquals("builtin-ak::builtin-sk::oob", Base64.decodeStr(state));
        }

    }

    @Nested
    @DisplayName("授权码换取令牌")
    class GetTokenByCodeTest {

        @Test
        @DisplayName("成功响应映射令牌且 expiredAt 为到期时间戳, 代理配置透传至执行函数")
        void getTokenByCode_success() {
            AtomicReference<String> capturedUrl = new AtomicReference<>();
            AtomicReference<ProxyConfig> capturedProxy = new AtomicReference<>();
            service.setTokenRequestExecutor((url, proxyConfig) -> {
                capturedUrl.set(url);
                capturedProxy.set(proxyConfig);
                return "{\"expires_in\":2592000,\"refresh_token\":\"122.rt\",\"access_token\":\"121.at\","
                        + "\"session_secret\":\"\",\"session_key\":\"\",\"scope\":\"basic netdisk\"}";
            });

            ProxyConfig proxyConfig = ProxyConfig.of("HTTP", "10.0.0.1", 8080, null, null);
            int before = (int) (System.currentTimeMillis() / 1000);
            OAuth2TokenDTO token = service.getTokenByCode("codeval", "ak", "sk", "oob", proxyConfig);
            int after = (int) (System.currentTimeMillis() / 1000);

            assertEquals("https://openapi.baidu.com/oauth/2.0/token?grant_type=authorization_code"
                    + "&code=codeval&client_id=ak&client_secret=sk&redirect_uri=oob", capturedUrl.get());
            // 代理配置须原样透传至底层执行函数, 保证授权换 token 走选定网络代理
            assertSame(proxyConfig, capturedProxy.get());
            assertTrue(token.isSuccess());
            assertEquals("121.at", token.getAccessToken());
            assertEquals("122.rt", token.getRefreshToken());
            // expires_in(有效期时长 2592000 秒)须转为到期时间戳: 请求时刻 + expires_in
            assertTrue(token.getExpiredAt() >= before + 2592000);
            assertTrue(token.getExpiredAt() <= after + 2592000);
        }

        @Test
        @DisplayName("redirectUri 为空时以配置默认值参与请求")
        void getTokenByCode_emptyRedirectUri_fallbackToConfig() {
            AtomicReference<String> capturedUrl = new AtomicReference<>();
            service.setTokenRequestExecutor((url, proxyConfig) -> {
                capturedUrl.set(url);
                return "{\"expires_in\":2592000,\"refresh_token\":\"122.rt\",\"access_token\":\"121.at\"}";
            });

            OAuth2TokenDTO token = service.getTokenByCode("codeval", "ak", "sk", null, ProxyConfig.disabled());

            assertTrue(capturedUrl.get().endsWith("&redirect_uri=oob"));
            assertEquals("oob", token.getRedirectUri());
        }

        @Test
        @DisplayName("授权参数中的特殊字符被严格编码")
        void getTokenByCode_specialCharacters() {
            AtomicReference<String> capturedUrl = new AtomicReference<>();
            service.setTokenRequestExecutor((url, proxyConfig) -> {
                capturedUrl.set(url);
                return "{\"expires_in\":3600,\"refresh_token\":\"rt\",\"access_token\":\"at\"}";
            });

            service.getTokenByCode("code+&=", "ak+", "sk&=", "https://zfile.example/callback?a=1&b=2",
                    ProxyConfig.disabled());

            assertEquals("https://openapi.baidu.com/oauth/2.0/token?grant_type=authorization_code"
                    + "&code=code%2B%26%3D&client_id=ak%2B&client_secret=sk%26%3D"
                    + "&redirect_uri=https%3A%2F%2Fzfile.example%2Fcallback%3Fa%3D1%26b%3D2", capturedUrl.get());
        }

        @Test
        @DisplayName("OAuth 错误响应翻译为失败结果且保留错误体")
        void getTokenByCode_errorResponse_shouldFail() {
            String errorBody = "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid authorization code\"}";
            service.setTokenRequestExecutor((url, proxyConfig) -> errorBody);

            OAuth2TokenDTO token = service.getTokenByCode("codeval", "ak", "sk", "oob", ProxyConfig.disabled());

            assertFalse(token.isSuccess());
            assertEquals(errorBody, token.getBody());
            assertNull(token.getAccessToken());
        }

        @Test
        @DisplayName("非 JSON 响应翻译为失败结果")
        void getTokenByCode_nonJsonResponse_shouldFail() {
            service.setTokenRequestExecutor((url, proxyConfig) -> "<html>gateway error</html>");

            OAuth2TokenDTO token = service.getTokenByCode("codeval", "ak", "sk", "oob", ProxyConfig.disabled());

            assertFalse(token.isSuccess());
            assertEquals("<html>gateway error</html>", token.getBody());
            assertNull(token.getAccessToken());
        }

        @Test
        @DisplayName("凭据为空时回退内置默认应用凭据参与令牌请求")
        void getTokenByCode_emptyCredential_fallbackToBuiltin() {
            ZFileProperties zFileProperties = new ZFileProperties();
            zFileProperties.getBaiduNetdisk().setClientId("builtin-ak");
            zFileProperties.getBaiduNetdisk().setClientSecret("builtin-sk");
            zFileProperties.getBaiduNetdisk().setRedirectUri("oob");
            ReflectionTestUtils.setField(service, "zFileProperties", zFileProperties);

            AtomicReference<String> capturedUrl = new AtomicReference<>();
            service.setTokenRequestExecutor((url, proxyConfig) -> {
                capturedUrl.set(url);
                return "{\"expires_in\":2592000,\"refresh_token\":\"122.rt\",\"access_token\":\"121.at\"}";
            });

            service.getTokenByCode("codeval", null, null, null, ProxyConfig.disabled());

            assertTrue(capturedUrl.get().contains("&client_id=builtin-ak&client_secret=builtin-sk&redirect_uri=oob"));
        }

    }

}