package im.zhaojun.zfile.module.user.service.login;

import cn.hutool.cache.Cache;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("ImgVerifyCodeService 单元测试")
class ImgVerifyCodeServiceTest {

    @Test
    @DisplayName("消费验证码后不应允许再次使用")
    @SuppressWarnings("unchecked")
    void checkAndRemoveCaptcha_reuse_shouldReject() {
        ImgVerifyCodeService service = new ImgVerifyCodeService();
        Cache<String, String> cache = (Cache<String, String>) ReflectionTestUtils.getField(
                service, "verifyCodeCache");
        cache.put("captcha-uuid", "ABCD");

        assertDoesNotThrow(() -> service.checkAndRemoveCaptcha("captcha-uuid", "abcd"));
        BizException exception = assertThrows(BizException.class,
                () -> service.checkAndRemoveCaptcha("captcha-uuid", "ABCD"));

        assertEquals(ErrorCode.BIZ_VERIFY_CODE_ERROR.getCode(), exception.getCode());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL, NULL", "unknown-uuid, NULL", "unknown-uuid, abcd"}, nullValues = "NULL")
    @DisplayName("缺少 uuid 或 uuid 不存在时应拒绝，不受验证码是否为空影响")
    void checkAndRemoveCaptcha_uuidMissingOrUnknown_shouldReject(String uuid, String code) {
        ImgVerifyCodeService service = new ImgVerifyCodeService();

        BizException exception = assertThrows(BizException.class,
                () -> service.checkAndRemoveCaptcha(uuid, code));

        assertEquals(ErrorCode.BIZ_VERIFY_CODE_ERROR.getCode(), exception.getCode());
    }

}