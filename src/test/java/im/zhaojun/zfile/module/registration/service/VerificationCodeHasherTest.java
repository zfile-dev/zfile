package im.zhaojun.zfile.module.registration.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("VerificationCodeHasher 单元测试")
class VerificationCodeHasherTest {

    private final VerificationCodeHasher hasher = new VerificationCodeHasher();

    @Test
    @DisplayName("正确验证码应匹配摘要")
    void matches_correctCode_shouldReturnTrue() {
        String salt = hasher.generateSalt();
        String hash = hasher.hash("123456", salt);

        assertTrue(hasher.matches("123456", salt, hash));
    }

    @Test
    @DisplayName("错误验证码不应匹配摘要")
    void matches_wrongCode_shouldReturnFalse() {
        String salt = hasher.generateSalt();
        String hash = hasher.hash("123456", salt);

        assertFalse(hasher.matches("654321", salt, hash));
    }

}