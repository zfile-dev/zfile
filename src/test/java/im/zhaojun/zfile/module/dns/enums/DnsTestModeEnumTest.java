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

@DisplayName("DnsTestModeEnum 解析")
class DnsTestModeEnumTest {

    @ParameterizedTest
    @CsvSource({"system,SYSTEM", "custom,CUSTOM", "BOTH,BOTH", "Both,BOTH"})
    @DisplayName("DNS 测试模式按取值或名称解析，忽略大小写")
    void dnsTestMode_parsesValueOrName(String raw, DnsTestModeEnum expected) {
        assertEquals(expected, DnsTestModeEnum.fromValue(raw));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    @DisplayName("DNS 测试模式为空白时解析为 null")
    void dnsTestMode_blankIsNull(String raw) {
        assertNull(DnsTestModeEnum.fromValue(raw));
    }

    @Test
    @DisplayName("未知 DNS 测试模式抛出带原值的异常")
    void dnsTestMode_unknownThrows() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> DnsTestModeEnum.fromValue("all"));

        assertEquals("未知 DNS 测试模式: all", e.getMessage());
    }

}