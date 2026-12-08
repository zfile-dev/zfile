package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PatternMatcherUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("PatternMatcherUtils 工具类测试")
class PatternMatcherUtilsTest {

    @Nested
    @DisplayName("testCompatibilityGlobPattern 方法测试")
    class TestCompatibilityGlobPatternTest {

        @Test
        @DisplayName("匹配 - 精确路径")
        void testGlobPattern_exactPath() {
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/folder1", "/folder1"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/folder1/folder2", "/folder1/folder2"));
        }

        @Test
        @DisplayName("匹配 - 通配符 **")
        void testGlobPattern_doubleWildcard() {
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/a/**", "/a"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/a/**", "/a/"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/a/**", "/a/b"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("/a/**", "/a/b/c"));
        }

        @Test
        @DisplayName("匹配 - 通配符 *")
        void testGlobPattern_singleWildcard() {
            // testCompatibilityGlobPattern 会在 test 后面加 "/xxx"
            // 所以 /a/* 匹配 /a/b 会变成 /a/* 匹配 /a/b/xxx，这可能不匹配
            // 单星号 * 只匹配一层目录
            assertFalse(PatternMatcherUtils.testCompatibilityGlobPattern("/a/*", "/a/b/c"));
        }

        @Test
        @DisplayName("匹配 - 不带前导斜杠的pattern")
        void testGlobPattern_noLeadingSlash() {
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("folder/**", "/folder"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern("folder/**", "/folder/sub"));
        }

        @Test
        @DisplayName("不匹配 - 不同路径")
        void testGlobPattern_notMatch() {
            assertFalse(PatternMatcherUtils.testCompatibilityGlobPattern("/a/**", "/b"));
            assertFalse(PatternMatcherUtils.testCompatibilityGlobPattern("/folder1", "/folder2"));
        }

        @Test
        @DisplayName("并发匹配时保持结果正确")
        void testGlobPattern_concurrentAccess() throws Exception {
            PatternMatcherUtils.clearPatternCache();
            ExecutorService executor = Executors.newFixedThreadPool(8);
            try {
                List<Future<Boolean>> futures = new ArrayList<>();
                for (int i = 0; i < 200; i++) {
                    int index = i;
                    futures.add(executor.submit(() -> PatternMatcherUtils.testCompatibilityGlobPattern(
                            "/folder-" + index + "/**", "/folder-" + index + "/child")));
                }

                for (Future<Boolean> future : futures) {
                    assertTrue(future.get());
                }
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("写入大量不同表达式后缓存数量仍有上界")
        void testGlobPattern_manyDistinctPatterns_shouldKeepCacheBounded() {
            PatternMatcherUtils.clearPatternCache();

            for (int i = 0; i < 1200; i++) {
                assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern(
                        "/folder-" + i + "/**", "/folder-" + i + "/child"));
            }

            int cachedCount = PatternMatcherUtils.cachedPatternCount();
            assertTrue(cachedCount > 0 && cachedCount < 1200, "缓存数量应小于写入的不同表达式数，实际: " + cachedCount);
        }

    }

    @Nested
    @DisplayName("validateGlobPattern 方法测试")
    class ValidateGlobPatternTest {

        @ParameterizedTest
        @ValueSource(strings = {"/docs/**", "*.{jpg,png}", "/a/[abc]", "/{,**/}*secret*/**", "folder"})
        @DisplayName("合法表达式校验通过")
        void validateGlobPattern_validPattern_shouldPass(String pattern) {
            assertDoesNotThrow(() -> PatternMatcherUtils.validateGlobPattern(pattern));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/docs/{", "/a/[", "{a,b", "/a/{b,{c}}", "\\"})
        @DisplayName("非法表达式抛出异常且消息包含表达式")
        void validateGlobPattern_invalidPattern_shouldThrowWithPattern(String pattern) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> PatternMatcherUtils.validateGlobPattern(pattern));

            assertTrue(exception.getMessage().contains(pattern), exception.getMessage());
            assertNotNull(exception.getCause());
        }

    }

}