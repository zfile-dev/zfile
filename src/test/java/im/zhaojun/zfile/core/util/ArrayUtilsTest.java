package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ArrayUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("ArrayUtils 工具类测试")
class ArrayUtilsTest {

    @Nested
    @DisplayName("isEmpty 方法测试")
    class IsEmptyTest {

        @Test
        @DisplayName("数组为空 - null")
        void isEmpty_null() {
            assertTrue(ArrayUtils.isEmpty(null));
        }

        @Test
        @DisplayName("数组为空 - 空数组")
        void isEmpty_emptyArray() {
            assertTrue(ArrayUtils.isEmpty(new String[]{}));
            assertTrue(ArrayUtils.isEmpty(new Integer[]{}));
        }

        @Test
        @DisplayName("数组不为空")
        void isEmpty_notEmpty() {
            assertFalse(ArrayUtils.isEmpty(new String[]{"a", "b"}));
            assertFalse(ArrayUtils.isEmpty(new Integer[]{1, 2, 3}));
        }

    }

    @Nested
    @DisplayName("isNotEmpty 方法测试")
    class IsNotEmptyTest {

        @Test
        @DisplayName("数组不为空 - 有元素")
        void isNotEmpty_hasElements() {
            assertTrue(ArrayUtils.isNotEmpty(new String[]{"a", "b"}));
            assertTrue(ArrayUtils.isNotEmpty(new Integer[]{1}));
        }

        @Test
        @DisplayName("数组为空 - null")
        void isNotEmpty_null() {
            assertFalse(ArrayUtils.isNotEmpty(null));
        }

        @Test
        @DisplayName("数组为空 - 空数组")
        void isNotEmpty_emptyArray() {
            assertFalse(ArrayUtils.isNotEmpty(new String[]{}));
        }

    }

}