package im.zhaojun.zfile.module.dns.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("DnsModeEnum 解析")
class DnsModeEnumTest {

    @ParameterizedTest
    @CsvSource({"system,SYSTEM", "CUSTOM,CUSTOM", "Custom,CUSTOM"})
    @DisplayName("DNS 模式按取值或名称解析，忽略大小写")
    void dnsMode_parsesValueOrName(String raw, DnsModeEnum expected) {
        assertEquals(expected, DnsModeEnum.fromValue(raw));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    @DisplayName("DNS 模式为空白时解析为 null")
    void dnsMode_blankIsNull(String raw) {
        assertNull(DnsModeEnum.fromValue(raw));
    }

    @Test
    @DisplayName("未知 DNS 模式抛出带原值的异常")
    void dnsMode_unknownThrows() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> DnsModeEnum.fromValue("both"));

        assertEquals("未知 DNS 模式: both", e.getMessage());
    }

}