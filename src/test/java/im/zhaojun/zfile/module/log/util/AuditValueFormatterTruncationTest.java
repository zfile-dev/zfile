package im.zhaojun.zfile.module.log.util;

import tools.jackson.core.type.TypeReference;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AuditValueFormatter detail JSON 截断测试
 *
 * @author zhaojun
 */
@DisplayName("AuditValueFormatter detail JSON 截断测试")
class AuditValueFormatterTruncationTest {

    @Nested
    @DisplayName("toSafeDetailJson 方法测试")
    class ToSafeDetailJsonTest {

        @Test
        @DisplayName("未超限的 JSON 原样返回")
        void toSafeDetailJson_underLimitReturnsOriginal() {
            String json = "{\"key\":\"value\"}";

            assertEquals(json, AuditValueFormatter.toSafeDetailJson(json, 1024));
        }

        @Test
        @DisplayName("null 返回 null")
        void toSafeDetailJson_nullReturnsNull() {
            assertNull(AuditValueFormatter.toSafeDetailJson(null, 1024));
        }

        @Test
        @DisplayName("超限时返回可解析的截断 stub 且不超出字节上限")
        void toSafeDetailJson_overLimitReturnsParseableStub() {
            String json = "{\"data\":\"" + "a".repeat(4096) + "\"}";
            int maxBytes = 1024;

            String result = AuditValueFormatter.toSafeDetailJson(json, maxBytes);

            assertTrue(result.getBytes(StandardCharsets.UTF_8).length <= maxBytes,
                    "stub 字节长度不应超出上限");
            Map<String, Object> stub = JsonUtil.parseObject(result, new TypeReference<>() {});
            assertEquals(Boolean.TRUE, stub.get("truncated"));
            assertEquals(json.getBytes(StandardCharsets.UTF_8).length,
                    ((Number) stub.get("originalSizeBytes")).intValue());
            assertEquals(maxBytes, ((Number) stub.get("limitBytes")).intValue());
        }

        @Test
        @DisplayName("preview 含大量转义字符时循环缩短直至 stub 不超限")
        void toSafeDetailJson_escapeHeavyPreviewShrinks() {
            String json = "{\"data\":\"" + "\\\"".repeat(4096) + "\"}";
            int maxBytes = 512;

            String result = AuditValueFormatter.toSafeDetailJson(json, maxBytes);

            assertTrue(result.getBytes(StandardCharsets.UTF_8).length <= maxBytes,
                    "转义放大后 stub 仍不应超出上限");
            Map<String, Object> stub = JsonUtil.parseObject(result, new TypeReference<>() {});
            assertEquals(Boolean.TRUE, stub.get("truncated"));
        }

    }

    @Nested
    @DisplayName("utf8SafeSubstring 方法测试")
    class Utf8SafeSubstringTest {

        @Test
        @DisplayName("ASCII 字符按字节数截取")
        void utf8SafeSubstring_ascii() {
            assertEquals("abc", AuditValueFormatter.utf8SafeSubstring("abcdef", 3));
        }

        @Test
        @DisplayName("多字节码点不被切断")
        void utf8SafeSubstring_multiByteNotSplit() {
            // "中" 为 3 字节，预算 4 字节只能容纳一个完整码点
            assertEquals("中", AuditValueFormatter.utf8SafeSubstring("中文", 4));
        }

        @Test
        @DisplayName("预算为零返回空串，null 返回 null")
        void utf8SafeSubstring_zeroBudgetAndNull() {
            assertEquals("", AuditValueFormatter.utf8SafeSubstring("abc", 0));
            assertNull(AuditValueFormatter.utf8SafeSubstring(null, 10));
        }

    }

}