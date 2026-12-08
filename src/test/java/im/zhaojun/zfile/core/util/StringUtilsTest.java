package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * StringUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("StringUtils 工具类测试")
class StringUtilsTest {

    @Nested
    @DisplayName("trimSlashes 方法测试")
    class TrimSlashesTest {

        @Test
        @DisplayName("移除前后所有斜杠 - 正常情况")
        void trimSlashes_normalCase() {
            assertEquals("folder1/file1", StringUtils.trimSlashes("/folder1/file1/"));
            assertEquals("folder1/file1", StringUtils.trimSlashes("///folder1/file1//"));
        }

        @Test
        @DisplayName("移除前后所有斜杠 - 空值处理")
        void trimSlashes_emptyValue() {
            assertNull(StringUtils.trimSlashes(null));
            assertEquals("", StringUtils.trimSlashes(""));
        }

        @Test
        @DisplayName("移除前后所有斜杠 - 只有斜杠")
        void trimSlashes_onlySlashes() {
            assertEquals("", StringUtils.trimSlashes("/"));
            assertEquals("", StringUtils.trimSlashes("///"));
        }

    }

    @Nested
    @DisplayName("trimStartSlashes 方法测试")
    class TrimStartSlashesTest {

        @Test
        @DisplayName("移除开头斜杠 - 正常情况")
        void trimStartSlashes_normalCase() {
            assertEquals("folder1/file1", StringUtils.trimStartSlashes("/folder1/file1"));
            assertEquals("folder1/file1", StringUtils.trimStartSlashes("//folder1/file1"));
        }

        @Test
        @DisplayName("移除开头斜杠 - 无斜杠")
        void trimStartSlashes_noSlash() {
            assertEquals("folder1/file1", StringUtils.trimStartSlashes("folder1/file1"));
        }

    }

    @Nested
    @DisplayName("splitLines 方法测试")
    class SplitLinesTest {

        @Test
        @DisplayName("每行去除首尾空白并忽略空白行")
        void splitLines_trimsEachLineAndSkipsBlankLines() {
            assertEquals(List.of("curl/*", "*bot*", "10.0.0.1"),
                    StringUtils.splitLines("  curl/*  \r\n\n \t \r\n*bot*\n10.0.0.1\r\n"));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = " \n \r\n ")
        @DisplayName("null 或只有空白时返回空列表")
        void splitLines_blankValueReturnsEmptyList(String value) {
            assertEquals(List.of(), StringUtils.splitLines(value));
        }

    }

    @Nested
    @DisplayName("trimEndSlashes 方法测试")
    class TrimEndSlashesTest {

        @Test
        @DisplayName("移除结尾斜杠 - 正常情况")
        void trimEndSlashes_normalCase() {
            assertEquals("/folder1/file1", StringUtils.trimEndSlashes("/folder1/file1/"));
            assertEquals("/folder1/file1", StringUtils.trimEndSlashes("/folder1/file1///"));
        }

        @Test
        @DisplayName("移除结尾斜杠 - 无斜杠")
        void trimEndSlashes_noSlash() {
            assertEquals("/folder1/file1", StringUtils.trimEndSlashes("/folder1/file1"));
        }

    }

    @Nested
    @DisplayName("normalizeAbsolutePath 方法测试")
    class NormalizeAbsolutePathTest {

        @ParameterizedTest(name = "[{index}] \"{0}\" -> {1}")
        @CsvSource(value = {
                "NIL, /",
                "'', /",
                "'  ', /",
                "/, /",
                "//, /",
                "a, /a",
                "/a/, /a",
                "//a//b/, /a/b",
                "a/b, /a/b",
                "/a/b//, /a/b",
                "' /a/ ', /a"
        }, nullValues = "NIL")
        @DisplayName("空白视为根路径，合并连续斜杠，补齐开头斜杠并去除末尾斜杠，根路径保留为 /")
        void normalizeAbsolutePath(String value, String expected) {
            assertEquals(expected, StringUtils.normalizeAbsolutePath(value));
        }

    }

    @Nested
    @DisplayName("isRootPath 方法测试")
    class IsRootPathTest {

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  ", "/", "//", "/ "})
        @DisplayName("null、空白和规范化后为 / 的路径是根路径")
        void isRootPath_rootValues(String value) {
            assertTrue(StringUtils.isRootPath(value));
        }

        @ParameterizedTest
        @ValueSource(strings = {"a", "/a", "/a/", "//a//"})
        @DisplayName("含路径段的路径不是根路径")
        void isRootPath_nonRootValues(String value) {
            assertFalse(StringUtils.isRootPath(value));
        }

    }

    @Nested
    @DisplayName("removeDuplicateSlashes 方法测试")
    class RemoveDuplicateSlashesTest {

        @Test
        @DisplayName("去除重复斜杠 - 正常情况")
        void removeDuplicateSlashes_normalCase() {
            assertEquals("/folder1/file1/", StringUtils.removeDuplicateSlashes("/folder1//file1/"));
            assertEquals("/folder1/file1/", StringUtils.removeDuplicateSlashes("/folder1////file1///"));
        }

        @Test
        @DisplayName("去除重复斜杠 - 保留协议头")
        void removeDuplicateSlashes_preserveProtocol() {
            assertEquals("http://example.com/path", StringUtils.removeDuplicateSlashes("http://example.com//path"));
            assertEquals("https://example.com/path/to/file", StringUtils.removeDuplicateSlashes("https://example.com///path//to//file"));
        }

        @Test
        @DisplayName("去除重复斜杠 - 去除协议头前的斜杠")
        void removeDuplicateSlashes_removeSlashBeforeProtocol() {
            assertEquals("http://example.com/path", StringUtils.removeDuplicateSlashes("/http://example.com/path"));
            assertEquals("https://example.com/path", StringUtils.removeDuplicateSlashes("//https://example.com/path"));
        }

        @Test
        @DisplayName("去除重复斜杠 - 空值处理")
        void removeDuplicateSlashes_emptyValue() {
            assertNull(StringUtils.removeDuplicateSlashes(null));
            assertEquals("", StringUtils.removeDuplicateSlashes(""));
        }

    }

    @Nested
    @DisplayName("concat 方法测试")
    class ConcatTest {

        @Test
        @DisplayName("拼接URL - 正常情况")
        void concat_normalCase() {
            assertEquals("/a/b/c", StringUtils.concat("a", "b", "c"));
            assertEquals("/folder1/folder2/file.txt", StringUtils.concat("/folder1", "/folder2/", "file.txt"));
        }

        @Test
        @DisplayName("拼接URL - 包含协议头")
        void concat_withProtocol() {
            assertEquals("http://example.com/path/file.txt", StringUtils.concat("http://example.com", "/path/", "file.txt"));
        }

        @Test
        @DisplayName("拼接URL - 空值处理")
        void concat_emptyValue() {
            assertEquals("/a/c", StringUtils.concat("a", null, "c"));
            assertEquals("/a/c", StringUtils.concat("a", "", "c"));
        }

    }

    @Nested
    @DisplayName("concatTrimStartSlashes 方法测试")
    class ConcatTrimStartSlashesTest {

        @Test
        @DisplayName("拼接并去除开头斜杠")
        void concatTrimStartSlashes_normalCase() {
            assertEquals("a/b/c", StringUtils.concatTrimStartSlashes("a", "b", "c"));
            assertEquals("folder1/folder2/file.txt", StringUtils.concatTrimStartSlashes("/folder1", "/folder2", "file.txt"));
        }

    }

    @Nested
    @DisplayName("concatTrimEndSlashes 方法测试")
    class ConcatTrimEndSlashesTest {

        @Test
        @DisplayName("拼接并去除结尾斜杠")
        void concatTrimEndSlashes_normalCase() {
            assertEquals("/a/b/c", StringUtils.concatTrimEndSlashes("a", "b", "c/"));
        }

    }

    @Nested
    @DisplayName("replaceHost 方法测试")
    class ReplaceHostTest {

        @Test
        @DisplayName("替换Host - 正常情况")
        void replaceHost_normalCase() {
            assertEquals("https://new.com/path/file.txt", StringUtils.replaceHost("http://old.com/path/file.txt", "https://new.com"));
        }

        @Test
        @DisplayName("替换Host - 带查询参数")
        void replaceHost_withQuery() {
            assertEquals("https://new.com/path?a=1", StringUtils.replaceHost("http://old.com/path?a=1", "https://new.com"));
        }

    }

    @Nested
    @DisplayName("decode 方法测试")
    class DecodeTest {

        @Test
        @DisplayName("URL解码 - 正常情况")
        void decode_normalCase() {
            String decoded = StringUtils.decode("%E6%96%87%E4%BB%B6%E5%90%8D.txt");
            assertEquals("文件名.txt", decoded);
        }

    }

    @Nested
    @DisplayName("encodeAllIgnoreSlashes 方法测试")
    class EncodeAllIgnoreSlashesTest {

        @Test
        @DisplayName("编码路径但保留斜杠")
        void encodeAllIgnoreSlashes_normalCase() {
            assertEquals("/path/%E6%96%87%E4%BB%B6%E5%A4%B9/file.txt",
                    StringUtils.encodeAllIgnoreSlashes("/path/文件夹/file.txt"));
        }

        @Test
        @DisplayName("编码路径 - 空值处理")
        void encodeAllIgnoreSlashes_emptyValue() {
            assertNull(StringUtils.encodeAllIgnoreSlashes(null));
            assertEquals("", StringUtils.encodeAllIgnoreSlashes(""));
        }

    }

    @Nested
    @DisplayName("removeAllLineBreaksAndTrim 方法测试")
    class RemoveAllLineBreaksAndTrimTest {

        @Test
        @DisplayName("移除换行符并trim")
        void removeAllLineBreaksAndTrim_normalCase() {
            // removeAllLineBreaks 会直接删除换行符，不会替换为空格
            assertEquals("helloworld", StringUtils.removeAllLineBreaksAndTrim("  hello\nworld  "));
            assertEquals("helloworld", StringUtils.removeAllLineBreaksAndTrim("hello\r\nworld"));
        }

        @Test
        @DisplayName("移除换行符 - 保留原有空格")
        void removeAllLineBreaksAndTrim_preserveSpaces() {
            assertEquals("hello world", StringUtils.removeAllLineBreaksAndTrim("  hello world  "));
        }

    }

    @Nested
    @DisplayName("trim 方法测试")
    class TrimTest {

        @Test
        @DisplayName("去除前后空格")
        void trim_normalCase() {
            assertEquals("hello", StringUtils.trim("  hello  "));
            assertEquals("hello world", StringUtils.trim("\thello world\t"));
        }

        @Test
        @DisplayName("去除前后空格 - 空值处理")
        void trim_nullValue() {
            assertNull(StringUtils.trim(null));
        }

    }

    @Nested
    @DisplayName("containsIgnoreCase 方法测试")
    class ContainsIgnoreCaseTest {

        @Test
        @DisplayName("忽略大小写包含判断")
        void containsIgnoreCase_normalCase() {
            assertTrue(StringUtils.containsIgnoreCase("Hello World", "hello"));
            assertTrue(StringUtils.containsIgnoreCase("Hello World", "WORLD"));
            assertFalse(StringUtils.containsIgnoreCase("Hello World", "xyz"));
        }

        @Test
        @DisplayName("忽略大小写包含判断 - 空值处理")
        void containsIgnoreCase_nullValue() {
            assertTrue(StringUtils.containsIgnoreCase(null, null));
            assertFalse(StringUtils.containsIgnoreCase(null, "test"));
        }

    }

}