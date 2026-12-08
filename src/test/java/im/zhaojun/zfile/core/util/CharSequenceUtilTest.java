package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CharSequenceUtil 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("CharSequenceUtil 工具类测试")
class CharSequenceUtilTest {

    @Nested
    @DisplayName("length 方法测试")
    class LengthTest {

        @ParameterizedTest
        @CsvSource({"hello, 5", "'', 0"})
        @DisplayName("获取长度 - 字符串")
        void length_string(String value, int expected) {
            assertEquals(expected, CharSequenceUtil.length(value));
        }

        @Test
        @DisplayName("获取长度 - null")
        void length_null() {
            assertEquals(0, CharSequenceUtil.length(null));
        }

    }

    @Nested
    @DisplayName("isEmpty/isNotEmpty 方法测试")
    class EmptyTest {

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("isEmpty/isNotEmpty - 空字符串")
        void isEmpty_empty(String value) {
            assertTrue(CharSequenceUtil.isEmpty(value));
            assertFalse(CharSequenceUtil.isNotEmpty(value));
        }

        @ParameterizedTest
        @ValueSource(strings = {"hello", " "})
        @DisplayName("isEmpty/isNotEmpty - 非空字符串")
        void isEmpty_notEmpty(String value) {
            assertFalse(CharSequenceUtil.isEmpty(value));
            assertTrue(CharSequenceUtil.isNotEmpty(value));
        }

    }

    @Nested
    @DisplayName("isAllEmpty 方法测试")
    class IsAllEmptyTest {

        @Test
        @DisplayName("全部为空")
        void isAllEmpty_allEmpty() {
            assertTrue(CharSequenceUtil.isAllEmpty());
            assertTrue(CharSequenceUtil.isAllEmpty("", null));
            assertTrue(CharSequenceUtil.isAllEmpty(null, null, ""));
        }

        @Test
        @DisplayName("非全部为空")
        void isAllEmpty_notAllEmpty() {
            assertFalse(CharSequenceUtil.isAllEmpty("123", ""));
            assertFalse(CharSequenceUtil.isAllEmpty("123", "abc"));
        }

    }

    @Nested
    @DisplayName("hasEmpty 方法测试")
    class HasEmptyTest {

        @Test
        @DisplayName("包含空字符串")
        void hasEmpty_hasEmpty() {
            assertTrue(CharSequenceUtil.hasEmpty());
            assertTrue(CharSequenceUtil.hasEmpty("", null));
            assertTrue(CharSequenceUtil.hasEmpty("123", ""));
        }

        @Test
        @DisplayName("不包含空字符串")
        void hasEmpty_noEmpty() {
            assertFalse(CharSequenceUtil.hasEmpty("123", "abc"));
            assertFalse(CharSequenceUtil.hasEmpty(" ", "\t", "\n"));
        }

    }

    @Nested
    @DisplayName("isBlank/isNotBlank 方法测试")
    class BlankTest {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        @DisplayName("isBlank/isNotBlank - 空白字符串")
        void isBlank_blank(String value) {
            assertTrue(CharSequenceUtil.isBlank(value));
            assertFalse(CharSequenceUtil.isNotBlank(value));
        }

        @ParameterizedTest
        @ValueSource(strings = {"hello", " hello "})
        @DisplayName("isBlank/isNotBlank - 非空白字符串")
        void isBlank_notBlank(String value) {
            assertFalse(CharSequenceUtil.isBlank(value));
            assertTrue(CharSequenceUtil.isNotBlank(value));
        }

    }

    @Nested
    @DisplayName("equals 方法测试")
    class EqualsTest {

        @Test
        @DisplayName("equals - 相等")
        void equals_equal() {
            assertTrue(CharSequenceUtil.equals("hello", "hello"));
            assertTrue(CharSequenceUtil.equals(null, null));
        }

        @Test
        @DisplayName("equals - 不相等")
        void equals_notEqual() {
            assertFalse(CharSequenceUtil.equals("hello", "world"));
            assertFalse(CharSequenceUtil.equals("hello", null));
            assertFalse(CharSequenceUtil.equals(null, "hello"));
            assertFalse(CharSequenceUtil.equals("hello", "HELLO"));
        }

        @Test
        @DisplayName("equalsIgnoreCase - 忽略大小写相等")
        void equalsIgnoreCase_equal() {
            assertTrue(CharSequenceUtil.equalsIgnoreCase("hello", "HELLO"));
            assertTrue(CharSequenceUtil.equalsIgnoreCase("Hello", "hELLO"));
        }

    }

    @Nested
    @DisplayName("split 方法测试")
    class SplitTest {

        @Test
        @DisplayName("split - 正常分割")
        void split_normal() {
            List<String> result = CharSequenceUtil.split("a,b,c", ",");
            assertEquals(3, result.size());
            assertEquals("a", result.get(0));
            assertEquals("b", result.get(1));
            assertEquals("c", result.get(2));
        }

        @Test
        @DisplayName("split - 带trim和忽略空串")
        void split_withTrimAndIgnoreEmpty() {
            List<String> result = CharSequenceUtil.split("a, b, , c", ",", true, true);
            assertEquals(3, result.size());
            assertEquals("a", result.get(0));
            assertEquals("b", result.get(1));
            assertEquals("c", result.get(2));
        }

    }

    @Nested
    @DisplayName("contains 方法测试")
    class ContainsTest {

        @ParameterizedTest
        @CsvSource({
                "hello world, world, true",
                "hello world, hello, true",
                "hello world, xyz, false"
        })
        @DisplayName("contains - 是否包含子串")
        void contains_substring(String text, String part, boolean expected) {
            assertEquals(expected, CharSequenceUtil.contains(text, part));
        }

        @Test
        @DisplayName("contains - null处理")
        void contains_null() {
            assertFalse(CharSequenceUtil.contains(null, "test"));
            assertFalse(CharSequenceUtil.contains("test", null));
        }

    }

    @Nested
    @DisplayName("containsAny 方法测试")
    class ContainsAnyTest {

        @Test
        @DisplayName("containsAny - 包含任意一个")
        void containsAny_contains() {
            assertTrue(CharSequenceUtil.containsAny("hello world", "xyz", "world"));
            assertTrue(CharSequenceUtil.containsAny("hello world", "hello", "test"));
        }

        @Test
        @DisplayName("containsAny - 不包含任何一个")
        void containsAny_notContains() {
            assertFalse(CharSequenceUtil.containsAny("hello world", "xyz", "abc"));
        }

    }

    @Nested
    @DisplayName("join 方法测试")
    class JoinTest {

        @Test
        @DisplayName("join - 数组")
        void join_array() {
            assertEquals("a,b,c", CharSequenceUtil.join(",", "a", "b", "c"));
            assertEquals("1-2-3", CharSequenceUtil.join("-", 1, 2, 3));
        }

        @Test
        @DisplayName("join - 集合")
        void join_collection() {
            assertEquals("a,b,c", CharSequenceUtil.join(",", List.of("a", "b", "c")));
        }

    }

    @Nested
    @DisplayName("startWith/endWith 方法测试")
    class StartEndWithTest {

        @Test
        @DisplayName("startWith - 以指定字符串开头")
        void startWith_starts() {
            assertTrue(CharSequenceUtil.startWith("hello world", "hello"));
            assertFalse(CharSequenceUtil.startWith("hello world", "world"));
        }

        @Test
        @DisplayName("startWithIgnoreCase - 忽略大小写")
        void startWithIgnoreCase() {
            assertTrue(CharSequenceUtil.startWithIgnoreCase("Hello World", "hello"));
            assertTrue(CharSequenceUtil.startWithIgnoreCase("HELLO world", "hello"));
        }

        @Test
        @DisplayName("endWith - 以指定字符串结尾")
        void endWith_ends() {
            assertTrue(CharSequenceUtil.endWith("hello world", "world"));
            assertFalse(CharSequenceUtil.endWith("hello world", "hello"));
        }

    }

    @Nested
    @DisplayName("removePrefix 方法测试")
    class RemovePrefixTest {

        @Test
        @DisplayName("removePrefix - 移除前缀")
        void removePrefix_hasPrefix() {
            assertEquals("world", CharSequenceUtil.removePrefix("hello world", "hello "));
        }

        @Test
        @DisplayName("removePrefix - 无前缀")
        void removePrefix_noPrefix() {
            assertEquals("hello world", CharSequenceUtil.removePrefix("hello world", "test"));
        }

        @Test
        @DisplayName("removePrefix - 空值处理")
        void removePrefix_null() {
            assertNull(CharSequenceUtil.removePrefix(null, "test"));
            assertEquals("hello", CharSequenceUtil.removePrefix("hello", null));
        }

    }

    @Nested
    @DisplayName("firstNonNull 方法测试")
    class FirstNonNullTest {

        @Test
        @DisplayName("firstNonNull - 返回第一个非空值")
        void firstNonNull_returnsFirst() {
            assertEquals("first", CharSequenceUtil.firstNonNull(null, "", "first", "second"));
            assertEquals("only", CharSequenceUtil.firstNonNull("only"));
        }

        @Test
        @DisplayName("firstNonNull - 全部为空")
        void firstNonNull_allNull() {
            assertNull(CharSequenceUtil.firstNonNull(null, "", null));
        }

    }

}