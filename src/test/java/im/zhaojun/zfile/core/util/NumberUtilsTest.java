package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NumberUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("NumberUtils 工具类测试")
class NumberUtilsTest {

    @Nested
    @DisplayName("isNotNullOrZero 方法测试")
    class IsNotNullOrZeroTest {

        @ParameterizedTest
        @ValueSource(ints = {1, 100, -1, -100})
        @DisplayName("判断非null且非0 - 正数与负数")
        void isNotNullOrZero_nonZero(int value) {
            assertTrue(NumberUtils.isNotNullOrZero(value));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = 0)
        @DisplayName("判断非null且非0 - null 与 0")
        void isNotNullOrZero_nullOrZero(Integer value) {
            assertFalse(NumberUtils.isNotNullOrZero(value));
        }

    }

    @Nested
    @DisplayName("positiveOrZero 方法测试")
    class PositiveOrZeroTest {

        @ParameterizedTest
        @CsvSource(value = {"NULL, 0", "-5, 0", "0, 0", "1, 1", "1024, 1024"}, nullValues = "NULL")
        @DisplayName("正数原样返回，null、0 和负数返回 0")
        void positiveOrZero(Integer number, int expected) {
            assertEquals(expected, NumberUtils.positiveOrZero(number));
        }

    }

}