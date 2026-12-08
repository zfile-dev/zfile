package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link ExceptionMessageUtils} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("ExceptionMessageUtils 异常原因摘要测试")
class ExceptionMessageUtilsTest {

    @Nested
    @DisplayName("messageOrTypeName 异常消息")
    class MessageOrTypeNameTest {

        @ParameterizedTest(name = "[{index}] \"{0}\" -> {1}")
        @CsvSource(value = {
                "参数无效, 参数无效",
                "NIL, IllegalStateException",
                "'   ', IllegalStateException"
        }, nullValues = "NIL")
        @DisplayName("消息为空白时取异常简单类名")
        void messageOrTypeName_fallsBackToSimpleClassNameWhenBlank(String message, String expected) {
            assertEquals(expected, ExceptionMessageUtils.messageOrTypeName(new IllegalStateException(message)));
        }

    }

    @Nested
    @DisplayName("rootCauseSummary 根因摘要")
    class RootCauseSummaryTest {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("文件访问根因同时显示失败类型和路径")
        void rootCauseSummary_distinguishesFileAccessFailures(boolean denied) {
            String path = "C:/data/files";
            IOException cause = denied ? new AccessDeniedException(path) : new NoSuchFileException(path);
            Throwable wrapper = new RuntimeException("初始化失败", cause);

            assertEquals((denied ? "权限不足，无法访问路径: " : "文件路径不存在: ") + path,
                    ExceptionMessageUtils.rootCauseSummary(wrapper));
        }

        @Test
        @DisplayName("取最内层 cause 的消息")
        void rootCauseSummary_usesInnermostCauseMessage() {
            Throwable root = new IOException("连接被拒绝: Connection refused");
            Throwable middle = new IllegalStateException("中间层", root);
            Throwable wrapper = new RuntimeException("外层包装", middle);

            assertEquals("连接被拒绝: Connection refused", ExceptionMessageUtils.rootCauseSummary(wrapper));
        }

        @Test
        @DisplayName("根因无消息时取根因类名而非外层消息")
        void rootCauseSummary_fallsBackToRootCauseClassName() {
            Throwable wrapper = new RuntimeException("外层", new NullPointerException());

            assertEquals("NullPointerException", ExceptionMessageUtils.rootCauseSummary(wrapper));
        }

        @Test
        @DisplayName("超过 200 个字符时截断为前 200 个字符")
        void rootCauseSummary_truncatesTo200Chars() {
            Throwable e = new RuntimeException("x".repeat(200) + "y".repeat(50));

            assertEquals("x".repeat(200), ExceptionMessageUtils.rootCauseSummary(e));
        }

    }

}