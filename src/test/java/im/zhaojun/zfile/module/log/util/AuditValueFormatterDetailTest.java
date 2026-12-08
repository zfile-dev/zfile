package im.zhaojun.zfile.module.log.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * AuditValueFormatter 审计明细构建测试
 *
 * @author zhaojun
 */
@DisplayName("AuditValueFormatter 审计明细构建测试")
class AuditValueFormatterDetailTest {

    @Nested
    @DisplayName("detail 方法测试")
    class DetailTest {

        @Test
        @DisplayName("按键值对构建并保持插入顺序")
        void detail_buildsOrderedMap() {
            Map<String, Object> detail = AuditValueFormatter.detail(
                    "storageKey", "local",
                    "count", 3);

            assertEquals(2, detail.size());
            assertEquals(List.of("storageKey", "count"), List.copyOf(detail.keySet()));
            assertEquals("local", detail.get("storageKey"));
            assertEquals(3, detail.get("count"));
        }

        @Test
        @DisplayName("值为 null 的键值对被跳过")
        void detail_skipsNullValues() {
            Map<String, Object> detail = AuditValueFormatter.detail(
                    "storageKey", "local",
                    "path", null,
                    "count", 1);

            assertEquals(Map.of("storageKey", "local", "count", 1), detail);
            assertFalse(detail.containsKey("path"));
        }

        @Test
        @DisplayName("空参数返回空 Map")
        void detail_emptyArgsReturnsEmptyMap() {
            assertEquals(Map.of(), AuditValueFormatter.detail());
        }

    }

    @Nested
    @DisplayName("detailWithMessage 方法测试")
    class DetailWithMessageTest {

        @Test
        @DisplayName("复制原明细并追加扩展键值对与消息")
        void detailWithMessage_appendsExtrasAndMessage() {
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("storageKey", "local");

            Map<String, Object> detail = AuditValueFormatter.detailWithMessage(
                    source, "创建成功", "successCount", 2);

            assertEquals(3, detail.size());
            assertEquals("local", detail.get("storageKey"));
            assertEquals(2, detail.get("successCount"));
            assertEquals("创建成功", detail.get("message"));
            // 原明细不被修改
            assertEquals(Map.of("storageKey", "local"), source);
        }

        @Test
        @DisplayName("扩展值为 null 或空白字符串被跳过")
        void detailWithMessage_skipsNullAndBlankExtras() {
            Map<String, Object> detail = AuditValueFormatter.detailWithMessage(
                    Map.of(), null,
                    "shareKey", " ",
                    "successCount", null);

            assertEquals(Map.of(), detail);
        }

        @Test
        @DisplayName("消息为 null 时不追加 message 键")
        void detailWithMessage_nullMessageOmitted() {
            Map<String, Object> detail = AuditValueFormatter.detailWithMessage(
                    Map.of("k", "v"), null);

            assertEquals(Map.of("k", "v"), detail);
        }

        @Test
        @DisplayName("消息中的 URL 被脱敏为占位符")
        void detailWithMessage_messageUrlSanitized() {
            Map<String, Object> detail = AuditValueFormatter.detailWithMessage(
                    Map.of(), "下载失败: https://example.com/pd/file?sign=secret");

            assertEquals("下载失败: [URL]", detail.get("message"));
        }

    }

}