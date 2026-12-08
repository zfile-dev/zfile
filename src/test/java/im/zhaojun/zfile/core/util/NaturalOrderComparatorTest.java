package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NaturalOrderComparator 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("NaturalOrderComparator 工具类测试")
class NaturalOrderComparatorTest {

    private final NaturalOrderComparator comparator = new NaturalOrderComparator();

    @Nested
    @DisplayName("基本比较测试")
    class BasicCompareTest {

        @Test
        @DisplayName("相等字符串")
        void compare_equal() {
            assertEquals(0, comparator.compare("abc", "abc"));
            assertEquals(0, comparator.compare("file1", "file1"));
        }

        @Test
        @DisplayName("纯字母比较")
        void compare_letters() {
            assertTrue(comparator.compare("abc", "def") < 0);
            assertTrue(comparator.compare("def", "abc") > 0);
        }

    }

    @Nested
    @DisplayName("数字自然排序测试")
    class NaturalNumberSortTest {

        @Test
        @DisplayName("带数字的文件名排序")
        void compare_numberedFiles() {
            assertTrue(comparator.compare("file1", "file2") < 0);
            assertTrue(comparator.compare("file2", "file10") < 0);
            assertTrue(comparator.compare("file9", "file10") < 0);
        }

        @Test
        @DisplayName("不同长度数字")
        void compare_differentLengthNumbers() {
            assertTrue(comparator.compare("1", "10") < 0);
            assertTrue(comparator.compare("2", "10") < 0);
            assertTrue(comparator.compare("9", "10") < 0);
        }

        @Test
        @DisplayName("前导零处理")
        void compare_leadingZeros() {
            // 数值相同的名称按前导零数量稳定排序，前导零更多者排在后面
            assertTrue(comparator.compare("file001", "file1") > 0);
            assertTrue(comparator.compare("file01", "file1") > 0);
        }

    }

    @Nested
    @DisplayName("混合内容排序测试")
    class MixedContentSortTest {

        @Test
        @DisplayName("字母和数字混合")
        void compare_mixed() {
            assertTrue(comparator.compare("abc1", "abc2") < 0);
            assertTrue(comparator.compare("abc10", "abc2") > 0);
        }

        @Test
        @DisplayName("多组数字")
        void compare_multipleNumbers() {
            assertTrue(comparator.compare("file1-1", "file1-2") < 0);
            assertTrue(comparator.compare("file1-10", "file1-2") > 0);
        }

    }

    @Nested
    @DisplayName("列表排序测试")
    class ListSortTest {

        @Test
        @DisplayName("文件列表自然排序")
        void sort_fileList() {
            List<String> files = Arrays.asList("file10", "file2", "file1", "file20", "file3");
            files.sort(comparator);

            assertEquals("file1", files.get(0));
            assertEquals("file2", files.get(1));
            assertEquals("file3", files.get(2));
            assertEquals("file10", files.get(3));
            assertEquals("file20", files.get(4));
        }

        @Test
        @DisplayName("点号属于数字串，位数更多的版本号排在后面")
        void sort_versions() {
            // "1.10" 被整体当作比 "1.9" 更长的数字串，因此排在 "2.0" 之后
            List<String> versions = Arrays.asList("v1.10", "v1.2", "v1.1", "v2.0", "v1.9");
            versions.sort(comparator);

            assertEquals(List.of("v1.1", "v1.2", "v1.9", "v2.0", "v1.10"), versions);
        }

        @Test
        @DisplayName("图片文件排序")
        void sort_images() {
            List<String> images = Arrays.asList("img100.jpg", "img2.jpg", "img10.jpg", "img1.jpg");
            images.sort(comparator);

            assertEquals("img1.jpg", images.get(0));
            assertEquals("img2.jpg", images.get(1));
            assertEquals("img10.jpg", images.get(2));
            assertEquals("img100.jpg", images.get(3));
        }

    }

    @Nested
    @DisplayName("边界情况测试")
    class EdgeCaseTest {

        @Test
        @DisplayName("空字符串")
        void compare_empty() {
            assertTrue(comparator.compare("", "a") < 0);
            assertTrue(comparator.compare("a", "") > 0);
            assertEquals(0, comparator.compare("", ""));
        }

        @Test
        @DisplayName("纯数字")
        void compare_pureNumbers() {
            assertTrue(comparator.compare("1", "2") < 0);
            assertTrue(comparator.compare("10", "2") > 0);
            assertTrue(comparator.compare("100", "99") > 0);
        }

        @Test
        @DisplayName("特殊字符")
        void compare_specialChars() {
            // 特殊字符按字符顺序比较
            assertTrue(comparator.compare("file-1", "file_1") < 0);
        }

    }

}