package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CollectionUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("CollectionUtils 工具类测试")
class CollectionUtilsTest {

    @Nested
    @DisplayName("isEmpty 方法测试")
    class IsEmptyTest {

        @Test
        @DisplayName("集合为空 - null")
        void isEmpty_null() {
            assertTrue(CollectionUtils.isEmpty(null));
        }

        @Test
        @DisplayName("集合为空 - 空集合")
        void isEmpty_emptyCollection() {
            assertTrue(CollectionUtils.isEmpty(new ArrayList<>()));
            assertTrue(CollectionUtils.isEmpty(new HashSet<>()));
        }

        @Test
        @DisplayName("集合不为空")
        void isEmpty_notEmpty() {
            assertFalse(CollectionUtils.isEmpty(List.of("a", "b")));
            assertFalse(CollectionUtils.isEmpty(Set.of(1, 2, 3)));
        }

    }

    @Nested
    @DisplayName("isNotEmpty 方法测试")
    class IsNotEmptyTest {

        @Test
        @DisplayName("集合不为空 - 有元素")
        void isNotEmpty_hasElements() {
            assertTrue(CollectionUtils.isNotEmpty(List.of("a", "b")));
        }

        @Test
        @DisplayName("集合为空 - null")
        void isNotEmpty_null() {
            assertFalse(CollectionUtils.isNotEmpty(null));
        }

        @Test
        @DisplayName("集合为空 - 空集合")
        void isNotEmpty_emptyCollection() {
            assertFalse(CollectionUtils.isNotEmpty(new ArrayList<>()));
        }

    }

    @Nested
    @DisplayName("getFirst 方法测试")
    class GetFirstTest {

        @Test
        @DisplayName("获取第一个元素 - 正常情况")
        void getFirst_normalCase() {
            assertEquals("a", CollectionUtils.getFirst(List.of("a", "b", "c")));
            assertEquals(Integer.valueOf(1), CollectionUtils.getFirst(List.of(1, 2, 3)));
        }

        @Test
        @DisplayName("获取第一个元素 - 空集合")
        void getFirst_emptyList() {
            assertNull(CollectionUtils.getFirst(new ArrayList<>()));
        }

        @Test
        @DisplayName("获取第一个元素 - null")
        void getFirst_null() {
            assertNull(CollectionUtils.getFirst(null));
        }

    }

}