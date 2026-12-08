package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpRange;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RequestUtils 测试类。
 */
@DisplayName("RequestUtils 测试")
class RequestUtilsTest {

    /** 5GB，超过 Integer.MAX_VALUE，用于验证大文件不溢出。 */
    private static final long FILE_SIZE_5GB = 5L * 1024 * 1024 * 1024;

    @Nested
    @DisplayName("resolveByteRangeSegment 字节区间计算")
    class ResolveByteRangeSegmentTest {

        @Test
        @DisplayName("首段 bytes=0-1023 → skip=0 length=1024")
        void firstSegment() {
            HttpRange range = HttpRange.createByteRange(0, 1023);
            RequestUtils.ByteRangeSegment segment = RequestUtils.resolveByteRangeSegment(range, FILE_SIZE_5GB);
            assertThat(segment.skip()).isEqualTo(0L);
            assertThat(segment.length()).isEqualTo(1024L);
        }

        @Test
        @DisplayName("非首段 bytes=1024-2047 → skip=1024 length=1024")
        void middleSegment() {
            HttpRange range = HttpRange.createByteRange(1024, 2047);
            RequestUtils.ByteRangeSegment segment = RequestUtils.resolveByteRangeSegment(range, FILE_SIZE_5GB);
            assertThat(segment.skip()).isEqualTo(1024L);
            assertThat(segment.length()).isEqualTo(1024L);
        }

        @Test
        @DisplayName("start 超过 2GB 时不发生 int 溢出")
        void startBeyond2GB_noOverflow() {
            long start = 3_000_000_000L; // > Integer.MAX_VALUE
            HttpRange range = HttpRange.createByteRange(start);
            RequestUtils.ByteRangeSegment segment = RequestUtils.resolveByteRangeSegment(range, FILE_SIZE_5GB);
            assertThat(segment.skip()).isEqualTo(start);
            assertThat(segment.length()).isEqualTo(FILE_SIZE_5GB - start);
        }

        @Test
        @DisplayName("start 恰为 2^31 时偏移仍为正(旧 int 强转会变负)")
        void startAtIntOverflowBoundary() {
            long start = 2_147_483_648L; // 2^31，int 强转会变 Integer.MIN_VALUE
            HttpRange range = HttpRange.createByteRange(start, start);
            RequestUtils.ByteRangeSegment segment = RequestUtils.resolveByteRangeSegment(range, FILE_SIZE_5GB);
            assertThat(segment.skip()).isEqualTo(start);
            assertThat(segment.skip()).isPositive();
            assertThat(segment.length()).isEqualTo(1L);
        }

        @Test
        @DisplayName("后缀 bytes=-500 → skip=fileSize-500 length=500")
        void suffixRange() {
            HttpRange range = HttpRange.createSuffixRange(500);
            RequestUtils.ByteRangeSegment segment = RequestUtils.resolveByteRangeSegment(range, FILE_SIZE_5GB);
            assertThat(segment.skip()).isEqualTo(FILE_SIZE_5GB - 500);
            assertThat(segment.length()).isEqualTo(500L);
        }

    }

    @Nested
    @DisplayName("resolveTotalSizeFromContentRange 文件总大小解析")
    class ResolveTotalSizeFromContentRangeTest {

        @Test
        @DisplayName("从 206 Content-Range 解析文件总大小")
        void resolveTotalSizeFromContentRange_partialResponse() {
            assertThat(RequestUtils.resolveTotalSizeFromContentRange(
                    "bytes 1048576-2097151/104857600", 1048576L))
                    .isEqualTo(104857600L);
        }

        @Test
        @DisplayName("支持大于 2GB 的文件总大小")
        void resolveTotalSizeFromContentRange_beyond2GB() {
            assertThat(RequestUtils.resolveTotalSizeFromContentRange(
                    "bytes 1024-2047/5368709120", 1024L))
                    .isEqualTo(5368709120L);
        }

        @Test
        @DisplayName("Content-Range 缺失时回退 Content-Length")
        void resolveTotalSizeFromContentRange_missingHeader() {
            assertThat(RequestUtils.resolveTotalSizeFromContentRange(null, 2048L)).isEqualTo(2048L);
        }

        @Test
        @DisplayName("总大小未知或格式异常时回退 Content-Length")
        void resolveTotalSizeFromContentRange_malformedHeader() {
            assertThat(RequestUtils.resolveTotalSizeFromContentRange("bytes 0-99/*", 100L)).isEqualTo(100L);
            assertThat(RequestUtils.resolveTotalSizeFromContentRange("malformed", 512L)).isEqualTo(512L);
            assertThat(RequestUtils.resolveTotalSizeFromContentRange("bytes 0-99/abc", 100L)).isEqualTo(100L);
        }

        @Test
        @DisplayName("两个响应头都缺失时返回 null")
        void resolveTotalSizeFromContentRange_allMissing() {
            assertThat(RequestUtils.resolveTotalSizeFromContentRange(null, null)).isNull();
        }

    }

}