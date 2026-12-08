package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.jwt.JWTUtil;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link OnlyOfficeCallbackTokenVerifier} 单元测试。
 * <p>
 * 验证回调 token 的读取顺序（Header、Bearer、body）及从两种 claim 结构读取已签名的回调数据。
 *
 * @author zhaojun
 */
@DisplayName("OnlyOfficeCallbackTokenVerifier 单元测试")
class OnlyOfficeCallbackTokenVerifierTest {

    private final OnlyOfficeCallbackTokenVerifier verifier = new OnlyOfficeCallbackTokenVerifier();

    private static final byte[] SECRET = "test-secret".getBytes(StandardCharsets.UTF_8);

    @Nested
    @DisplayName("resolveToken")
    class ResolveTokenTest {

        @Test
        @DisplayName("Bearer 前缀的 Authorization 头应去前缀返回 token")
        void resolveToken_bearerHeader_stripsPrefix() {
            assertEquals("abc.def.ghi", verifier.resolveToken("Bearer abc.def.ghi", null));
        }

        @Test
        @DisplayName("Bearer 前缀大小写不敏感")
        void resolveToken_bearerHeaderCaseInsensitive() {
            assertEquals("abc", verifier.resolveToken("bearer abc", null));
        }

        @Test
        @DisplayName("无 Bearer 前缀的 Authorization 头整体作为 token")
        void resolveToken_headerWithoutPrefix() {
            assertEquals("rawtoken", verifier.resolveToken("rawtoken", null));
        }

        @Test
        @DisplayName("Header 为空时回退 body token")
        void resolveToken_blankHeader_fallbackToBody() {
            assertEquals("bodytok", verifier.resolveToken("   ", "bodytok"));
            assertEquals("bodytok", verifier.resolveToken(null, "bodytok"));
        }

        @Test
        @DisplayName("Header 与 body 均空返回 null")
        void resolveToken_bothBlank_returnsNull() {
            assertNull(verifier.resolveToken(null, null));
            assertNull(verifier.resolveToken("  ", "  "));
        }

    }

    @Nested
    @DisplayName("parseVerifiedCallback")
    class ParseVerifiedCallbackTest {

        @Test
        @DisplayName("token-in-body 结构从顶层 claim 读取回调字段")
        void parseVerifiedCallback_topLevelClaims() {
            String token = JWTUtil.createToken(Map.of("key", "k-123", "status", 2, "url", "http://ds/cache/a.docx"), SECRET);

            OnlyOfficeCallback callback = verifier.parseVerifiedCallback(token);

            assertEquals("k-123", callback.getKey());
            assertEquals(2, callback.getStatus());
            assertEquals("http://ds/cache/a.docx", callback.getUrl());
        }

        @Test
        @DisplayName("token-in-header 结构从 payload claim 读取回调字段")
        void parseVerifiedCallback_wrappedPayload() {
            String token = JWTUtil.createToken(Map.of("payload",
                    Map.of("key", "k-123", "status", 6, "url", "http://ds/cache/b.docx")), SECRET);

            OnlyOfficeCallback callback = verifier.parseVerifiedCallback(token);

            assertEquals("k-123", callback.getKey());
            assertEquals(6, callback.getStatus());
            assertEquals("http://ds/cache/b.docx", callback.getUrl());
        }

        @Test
        @DisplayName("只含 document.key 的编辑器配置 token 不视为回调数据")
        void parseVerifiedCallback_editorConfigToken_returnsNull() {
            String token = JWTUtil.createToken(Map.<String, Object>of("document", Map.of("key", "k-123")), SECRET);

            assertNull(verifier.parseVerifiedCallback(token));
        }

        @Test
        @DisplayName("无法解析的 token 返回 null")
        void parseVerifiedCallback_invalidToken_returnsNull() {
            assertNull(verifier.parseVerifiedCallback("not-a-jwt"));
        }

    }

}