package im.zhaojun.zfile.core.util.crypto;

import cn.hutool.crypto.symmetric.SymmetricCrypto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link SystemKeySigner} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("SystemKeySigner 系统密钥签名工具测试")
class SystemKeySignerTest {

    private static final String KEY = "0123456789abcdef0123456789abcdef";

    private static final String OTHER_KEY = "fedcba9876543210fedcba9876543210";

    private static final String CONTENT = "share-1\n/docs/a.txt\n1700000000000";

    /**
     * 用 RFC 4231 测试向量 2 固定算法与输出格式，防止签名实现偏离 HMAC-SHA256 十六进制。
     */
    private static final String RFC4231_CASE2_HEX =
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843";

    @Nested
    @DisplayName("hmacSha256Hex")
    class HmacSha256HexTest {

        @Test
        @DisplayName("输出与 RFC 4231 向量一致")
        void hmacSha256Hex_matchesRfcVector() {
            assertEquals(RFC4231_CASE2_HEX, SystemKeySigner.hmacSha256Hex("Jefe", "what do ya want for nothing?"));
        }

        @Test
        @DisplayName("同一 key 与内容重复签名结果相同")
        void hmacSha256Hex_sameInput_isReproducible() {
            assertEquals(SystemKeySigner.hmacSha256Hex(KEY, CONTENT), SystemKeySigner.hmacSha256Hex(KEY, CONTENT));
        }

        @Test
        @DisplayName("不同 key 或不同内容得到不同签名")
        void hmacSha256Hex_differentKeyOrContent_differs() {
            String sign = SystemKeySigner.hmacSha256Hex(KEY, CONTENT);

            assertNotEquals(sign, SystemKeySigner.hmacSha256Hex(OTHER_KEY, CONTENT));
            assertNotEquals(sign, SystemKeySigner.hmacSha256Hex(KEY, CONTENT + "x"));
        }

    }

    @Nested
    @DisplayName("verifyHmac")
    class VerifyHmacTest {

        @Test
        @DisplayName("合法签名校验通过")
        void verifyHmac_validSign_returnsTrue() {
            assertTrue(SystemKeySigner.verifyHmac(KEY, CONTENT, SystemKeySigner.hmacSha256Hex(KEY, CONTENT)));
        }

        @Test
        @DisplayName("其他 key 签发的签名校验失败")
        void verifyHmac_signFromOtherKey_returnsFalse() {
            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT, SystemKeySigner.hmacSha256Hex(OTHER_KEY, CONTENT)));
        }

        @Test
        @DisplayName("内容被篡改时校验失败")
        void verifyHmac_tamperedContent_returnsFalse() {
            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT + "x", SystemKeySigner.hmacSha256Hex(KEY, CONTENT)));
        }

        @Test
        @DisplayName("签名末位被改、被截断或为空时校验失败")
        void verifyHmac_malformedSign_returnsFalse() {
            String sign = SystemKeySigner.hmacSha256Hex(KEY, CONTENT);
            String lastFlipped = sign.substring(0, sign.length() - 1) + (sign.endsWith("0") ? "1" : "0");

            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT, lastFlipped));
            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT, sign.substring(0, sign.length() - 1)));
            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT, ""));
            assertFalse(SystemKeySigner.verifyHmac(KEY, CONTENT, null));
        }

    }

    @Nested
    @DisplayName("constantTimeEquals")
    class ConstantTimeEqualsTest {

        @Test
        @DisplayName("相同内容返回 true，不同内容返回 false")
        void constantTimeEquals_comparesContent() {
            assertTrue(SystemKeySigner.constantTimeEquals("abc123", "abc123"));
            assertFalse(SystemKeySigner.constantTimeEquals("abc123", "abc124"));
            assertFalse(SystemKeySigner.constantTimeEquals("abc123", "abc12"));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"abc123"})
        @DisplayName("任一参数为 null 时返回 false")
        void constantTimeEquals_nullArgument_returnsFalse(String other) {
            assertFalse(SystemKeySigner.constantTimeEquals(null, other));
            assertFalse(SystemKeySigner.constantTimeEquals(other, null));
        }

    }

    @Nested
    @DisplayName("aes")
    class AesTest {

        @Test
        @DisplayName("同一 key 返回同一实例，不同 key 返回不同实例")
        void aes_cachesInstancePerKey() {
            SymmetricCrypto first = SystemKeySigner.aes(KEY);

            assertSame(first, SystemKeySigner.aes(KEY));
            assertNotSame(first, SystemKeySigner.aes(OTHER_KEY));
        }

        @Test
        @DisplayName("加密结果只能用同一 key 解密")
        void aes_roundTrip_requiresSameKey() {
            String cipherHex = SystemKeySigner.aes(KEY).encryptHex("payload");

            assertEquals("payload", SystemKeySigner.aes(KEY).decryptStr(cipherHex));
            assertNotEquals("payload", decryptOrNull(SystemKeySigner.aes(OTHER_KEY), cipherHex));
        }

        private String decryptOrNull(SymmetricCrypto aes, String cipherHex) {
            try {
                return aes.decryptStr(cipherHex);
            } catch (RuntimeException e) {
                return null;
            }
        }

    }

}