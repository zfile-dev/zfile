package im.zhaojun.zfile.module.sso.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SsoEmailMaskUtils")
class SsoEmailMaskUtilsTest {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(value = {
            "alice@example.com, a***@example.com",
            "a@b.c, a***@b.c",
            "no-at-sign, ***",
            "@example.com, ***",
            "'   ', NULL",
            "NULL, NULL",
    }, nullValues = "NULL")
    @DisplayName("保留首字符与域名，缺少有效本地部分时整体隐藏，空值返回 null")
    void maskEmail(String email, String expected) {
        assertThat(SsoEmailMaskUtils.maskEmail(email)).isEqualTo(expected);
    }

}