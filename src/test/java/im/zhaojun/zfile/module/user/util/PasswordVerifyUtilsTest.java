package im.zhaojun.zfile.module.user.util;

import im.zhaojun.zfile.core.exception.core.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PasswordVerifyUtils 密码哈希工具类测试。期望哈希值由 Python hashlib 独立计算。
 *
 * @author zhaojun
 */
@DisplayName("PasswordVerifyUtils 密码哈希工具类测试")
class PasswordVerifyUtilsTest {

    /** md5("admin")，无盐旧格式。 */
    private static final String LEGACY_UNSALTED_ADMIN = "21232f297a57a5a743894a0e4a801fc3";

    private static final String LEGACY_SALT = "0123456789abcdef0123456789abcdef";

    /** md5(sha1("myPassword123") + LEGACY_SALT)，加盐旧格式。 */
    private static final String LEGACY_SALTED_HASH = "ce69cfe80a9945f9ab0b792bd0b93efd";

    /** PBKDF2-HMAC-SHA256("pwd", 盐 0x01..0x10, 1000 次)。 */
    private static final String PBKDF2_LOW_ITERATIONS =
            "pbkdf2_sha256$1000$AQIDBAUGBwgJCgsMDQ4PEA==$OiWOzpg2WUUGaVuqdRHXtsrTrgactMfzVnJOYxyHjAo=";

    /** PBKDF2-HMAC-SHA256("中文密码" 的 UTF-8 字节, 盐 0x01..0x10, 310000 次)。 */
    private static final String PBKDF2_CURRENT_ITERATIONS =
            "pbkdf2_sha256$310000$AQIDBAUGBwgJCgsMDQ4PEA==$WbgBGRoZ072QNorbst/7vR/WKDTsdubacpXY8LZaNpk=";

    @Nested
    @DisplayName("当前格式")
    class CurrentFormatTest {

        @ParameterizedTest
        @ValueSource(strings = {"myPassword123", "中文密码", "pass with spaces", "!@#$%^&*()", ""})
        @DisplayName("生成的哈希可用原密码校验通过，其他密码校验失败")
        void hash_verifyWithRawPassword(String rawPassword) {
            String hash = PasswordVerifyUtils.hash(rawPassword);

            assertTrue(PasswordVerifyUtils.verify(hash, PasswordVerifyUtils.NO_SALT, rawPassword));
            assertFalse(PasswordVerifyUtils.verify(hash, PasswordVerifyUtils.NO_SALT, rawPassword + "x"));
        }

        @Test
        @DisplayName("同一密码每次生成的哈希不同")
        void hash_samePassword_usesRandomSalt() {
            assertNotEquals(PasswordVerifyUtils.hash("same-password"), PasswordVerifyUtils.hash("same-password"));
        }

        @Test
        @DisplayName("其他实现按同一格式生成的哈希可以校验通过，且无需重新生成")
        void verify_externallyComputedHash_matches() {
            assertTrue(PasswordVerifyUtils.verify(PBKDF2_CURRENT_ITERATIONS, null, "中文密码"));
            assertFalse(PasswordVerifyUtils.needsRehash(PBKDF2_CURRENT_ITERATIONS));
        }

        @Test
        @DisplayName("迭代次数低于当前值的哈希仍可校验，但需要重新生成")
        void verify_lowIterations_matchesAndNeedsRehash() {
            assertTrue(PasswordVerifyUtils.verify(PBKDF2_LOW_ITERATIONS, null, "pwd"));
            assertTrue(PasswordVerifyUtils.needsRehash(PBKDF2_LOW_ITERATIONS));
        }

        @ParameterizedTest
        @ValueSource(strings = {"pbkdf2_sha256$1000$AQID", "pbkdf2_sha256$abc$AQID$AQID", "pbkdf2_sha256$1000$***$AQID"})
        @DisplayName("哈希格式损坏时报错而不是按密码错误处理")
        void verify_malformedHash_throws(String malformedHash) {
            assertThrows(SystemException.class, () -> PasswordVerifyUtils.verify(malformedHash, null, "pwd"));
        }

    }

    @Nested
    @DisplayName("旧格式兼容")
    class LegacyFormatTest {

        @ParameterizedTest
        @CsvSource(value = {"NULL", "''"}, nullValues = "NULL")
        @DisplayName("无盐 md5 哈希可以校验，且需要重新生成")
        void verify_legacyUnsalted(String emptySalt) {
            assertTrue(PasswordVerifyUtils.verify(LEGACY_UNSALTED_ADMIN, emptySalt, "admin"));
            assertFalse(PasswordVerifyUtils.verify(LEGACY_UNSALTED_ADMIN, emptySalt, "wrongPassword"));
            assertTrue(PasswordVerifyUtils.needsRehash(LEGACY_UNSALTED_ADMIN));
        }

        @Test
        @DisplayName("加盐 md5(sha1) 哈希可以校验，盐值错误时失败，且需要重新生成")
        void verify_legacySalted() {
            assertTrue(PasswordVerifyUtils.verify(LEGACY_SALTED_HASH, LEGACY_SALT, "myPassword123"));
            assertFalse(PasswordVerifyUtils.verify(LEGACY_SALTED_HASH, LEGACY_SALT, "wrongPassword"));
            assertFalse(PasswordVerifyUtils.verify(LEGACY_SALTED_HASH, "wrongsalt12345678901234567890ab", "myPassword123"));
            assertTrue(PasswordVerifyUtils.needsRehash(LEGACY_SALTED_HASH));
        }

    }

}