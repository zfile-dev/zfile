package im.zhaojun.zfile.module.storage.constant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link ReservedStorageKeywords} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("系统根路径保留词测试")
class ReservedStorageKeywordsTest {

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource({"favorite, true", "FORCE-CHANGE-PASSWORD, true", "/webdav/, true", "my-favorite, false", "'', false"})
    @DisplayName("保留词忽略大小写和首尾斜杠，只匹配完整路径段")
    void isReserved(String value, boolean expected) {
        assertEquals(expected, ReservedStorageKeywords.isReserved(value));
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @CsvSource({"local_01-test, true", "local/test, false", "' local ', false", "'', false"})
    @DisplayName("路径段只允许字母、数字、下划线和短横线")
    void isValidPathSegment(String value, boolean expected) {
        assertEquals(expected, ReservedStorageKeywords.isValidPathSegment(value));
    }

    @ParameterizedTest(name = "length={0} -> {1}")
    @CsvSource({"64, true", "65, false"})
    @DisplayName("路径段最长 64 个字符")
    void isValidPathSegment_length(int length, boolean expected) {
        assertEquals(expected, ReservedStorageKeywords.isValidPathSegment("a".repeat(length)));
    }

}