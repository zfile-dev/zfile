package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.module.config.service.SystemConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static cn.hutool.crypto.SecureUtil.hmacSha256;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@DisplayName("ShareDownloadSignService 分享下载签名测试")
class ShareDownloadSignServiceTest {

    private static final String HMAC_KEY = "0123456789abcdef0123456789abcdef";

    private ShareDownloadSignService service;

    @BeforeEach
    void setUp() {
        SystemConfigService systemConfigService = Mockito.mock(SystemConfigService.class);
        when(systemConfigService.getAesHexKeyOrGenerate()).thenReturn(HMAC_KEY);
        service = new ShareDownloadSignService(systemConfigService);
    }

    @Nested
    @DisplayName("生成和验证")
    class GenerateAndValidateTest {

        @Test
        @DisplayName("生成的签名应能验证且路径会规范化")
        void generate_roundTrip_shouldValidateNormalizedPath() {
            String token = service.generate("share-1", "docs//a.txt");

            assertNotNull(token);
            assertTrue(service.validate("share-1", "/docs/a.txt", token));
        }

        @Test
        @DisplayName("分享 key、路径或签名被篡改时验证失败")
        void validate_tamperedArguments_shouldReturnFalse() {
            String token = service.generate("share-1", "/docs/a.txt");
            String tamperedToken = token.substring(0, token.length() - 1)
                    + (token.endsWith("0") ? "1" : "0");

            assertFalse(service.validate("other-share", "/docs/a.txt", token));
            assertFalse(service.validate("share-1", "/docs/other.txt", token));
            assertFalse(service.validate("share-1", "/docs/a.txt", tamperedToken));
        }

    }

    @Nested
    @DisplayName("无效 token")
    class InvalidTokenTest {

        @Test
        @DisplayName("空值、错误分段和非法 Base64 应验证失败")
        void validate_malformedToken_shouldReturnFalse() {
            assertFalse(service.validate("share-1", "/docs/a.txt", null));
            assertFalse(service.validate("share-1", "/docs/a.txt", ""));
            assertFalse(service.validate("share-1", "/docs/a.txt", "only-one-part"));
            String malformedEncoded = "%%%";
            String malformedToken = malformedEncoded + "."
                    + hmacSha256(HMAC_KEY.getBytes(StandardCharsets.UTF_8)).digestHex(malformedEncoded);
            assertFalse(service.validate("share-1", "/docs/a.txt", malformedToken));
        }

        @Test
        @DisplayName("过期 token 应验证失败")
        void validate_expiredToken_shouldReturnFalse() {
            String token = token("share-1", "/docs/a.txt", System.currentTimeMillis() - 1);

            assertFalse(service.validate("share-1", "/docs/a.txt", token));
        }

    }

    private String token(String shareKey, String path, long expireAt) {
        String payload = shareKey + "\n" + path + "\n" + expireAt;
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = hmacSha256(HMAC_KEY.getBytes(StandardCharsets.UTF_8)).digestHex(encoded);
        return encoded + "." + signature;
    }

}