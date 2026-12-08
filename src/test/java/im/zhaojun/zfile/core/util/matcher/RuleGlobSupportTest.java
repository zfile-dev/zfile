package im.zhaojun.zfile.core.util.matcher;

import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RuleGlobSupport} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("RuleGlobSupport 单元测试")
class RuleGlobSupportTest {

    private static final String RULE_NAME = "测试规则";

    private final RuleGlobSupport ruleGlobSupport = new RuleGlobSupport(RULE_NAME);

    @Nested
    @DisplayName("normalizePathRequired")
    class NormalizePathRequiredTest {

        @Test
        @DisplayName("匹配目标应规范化为绝对路径")
        void normalizePathRequired_shouldNormalize() {
            assertEquals("/docs/guide", ruleGlobSupport.normalizePathRequired(" docs//guide/ ", "FOLDER_ONLY"));
        }


        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  "})
        @DisplayName("匹配目标为空白时应抛出以规则名称开头并含匹配模式的异常")
        void normalizePathRequired_blank_shouldThrow(String path) {
            BizException exception = assertThrows(BizException.class,
                    () -> ruleGlobSupport.normalizePathRequired(path, "FOLDER_ONLY"));

            assertTrue(exception.getMessage().startsWith(RULE_NAME));
            assertTrue(exception.getMessage().contains("FOLDER_ONLY"));
        }

    }

    @Nested
    @DisplayName("validateKeyword")
    class ValidateKeywordTest {

        @Test
        @DisplayName("关键字应去除首尾空白后返回")
        void validateKeyword_shouldTrim() {
            assertEquals("docs", ruleGlobSupport.validateKeyword(" docs "));
        }


        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  ", "a/b", "a*", "a?", "{a", "a}", "[a", "a]"})
        @DisplayName("关键字为空白或含 / 与 Glob 元字符时应抛出以规则名称开头的异常")
        void validateKeyword_invalid_shouldThrow(String keyword) {
            BizException exception = assertThrows(BizException.class, () -> ruleGlobSupport.validateKeyword(keyword));

            assertTrue(exception.getMessage().startsWith(RULE_NAME));
        }

    }

    @Nested
    @DisplayName("requireCustomGlob")
    class RequireCustomGlobTest {

        @ParameterizedTest(name = "[{index}] expression={0}, matchTarget={1} -> {2}")
        @CsvSource(value = {
                "/a/**, /b, /a/**",
                "'  ', /b, /b",
                "NIL, /b, /b"
        }, nullValues = "NIL")
        @DisplayName("优先取 expression，为空白时取 matchTarget")
        void requireCustomGlob_shouldReturnFirstNotBlank(String expression, String matchTarget, String expected) {
            assertEquals(expected, ruleGlobSupport.requireCustomGlob(expression, matchTarget));
        }


        @Test
        @DisplayName("两者均为空白时应抛出异常")
        void requireCustomGlob_bothBlank_shouldThrow() {
            assertThrows(BizException.class, () -> ruleGlobSupport.requireCustomGlob(" ", null));
        }

    }

    @Nested
    @DisplayName("Glob 结构判断")
    class GlobTokenTest {

        @ParameterizedTest
        @ValueSource(strings = {"/doc?", "/{a,b}", "/docs/[ab]", "/a}"})
        @DisplayName("含 ?、{、}、[、] 时判定为复杂 Glob")
        void containsComplexGlobToken_shouldDetect(String expression) {
            assertTrue(RuleGlobSupport.containsComplexGlobToken(expression));
        }


        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"/docs/*/**", "/docs"})
        @DisplayName("只含 * 的表达式不是复杂 Glob")
        void containsComplexGlobToken_shouldIgnoreStar(String expression) {
            assertFalse(RuleGlobSupport.containsComplexGlobToken(expression));
        }


        @ParameterizedTest
        @ValueSource(strings = {"/a/**/b", "**/b", "/**/*.md"})
        @DisplayName("非末尾位置的 ** 判定为中间双星号")
        void containsMidDoubleStar_shouldDetect(String expression) {
            assertTrue(RuleGlobSupport.containsMidDoubleStar(expression));
        }


        @ParameterizedTest
        @ValueSource(strings = {"/a/**", "/a/**/", "/a/*", "/a"})
        @DisplayName("末尾的 /** 或 /**/ 以及不含 ** 的表达式不是中间双星号")
        void containsMidDoubleStar_shouldIgnoreTrailing(String expression) {
            assertFalse(RuleGlobSupport.containsMidDoubleStar(expression));
        }

    }

}