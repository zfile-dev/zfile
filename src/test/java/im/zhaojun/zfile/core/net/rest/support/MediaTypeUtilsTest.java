package im.zhaojun.zfile.core.net.rest.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MediaTypeUtils 媒体类型判断工具测试类。
 */
@DisplayName("MediaTypeUtils 媒体类型工具测试")
class MediaTypeUtilsTest {

    @Nested
    @DisplayName("isText() 文本类型判断测试")
    class IsTextTest {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(nullValues = "null", value = {
                "null, false",
                "text/plain, true",
                "text/html, true",
                "text/xml, true",
                "text/css, true",
                "text/javascript, true",
                "application/json, true",
                "application/xml, true",
                "application/javascript, true",
                "application/x-www-form-urlencoded, true",
                "application/yaml, true",
                "application/x-yaml, true",
                "application/problem+json, true",
                "application/vnd.api+json, true",
                "application/soap+xml, true",
                "application/rss+xml, true",
                "application/vnd.custom+yaml, true",
                "application/octet-stream, false",
                "image/png, false",
                "image/jpeg, false",
                "image/gif, false"
        })
        @DisplayName("text/*、常见文本类 application 类型及 +json/+xml/+yaml 后缀视为文本")
        void isText(String mediaType, boolean expected) {
            assertThat(MediaTypeUtils.isText(parse(mediaType))).isEqualTo(expected);
        }

    }

    @Nested
    @DisplayName("isPureBinary() 纯二进制类型判断测试")
    class IsPureBinaryTest {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(nullValues = "null", value = {
                "null, false",
                "image/png, true",
                "image/jpeg, true",
                "image/gif, true",
                "image/webp, true",
                "image/bmp, true",
                "image/svg+xml, false",
                "audio/mpeg, true",
                "audio/wav, true",
                "audio/ogg, true",
                "video/mp4, true",
                "video/webm, true",
                "video/quicktime, true",
                "application/octet-stream, true",
                "application/zip, true",
                "application/gzip, true",
                "application/x-gzip, true",
                "application/x-tar, true",
                "application/x-rar-compressed, true",
                "application/x-7z-compressed, true",
                "application/pdf, true",
                "application/json, false",
                "text/plain, false",
                "text/html, false"
        })
        @DisplayName("图片（SVG 除外）、音视频、压缩包、PDF 和 octet-stream 视为纯二进制")
        void isPureBinary(String mediaType, boolean expected) {
            assertThat(MediaTypeUtils.isPureBinary(parse(mediaType))).isEqualTo(expected);
        }

    }

    @Nested
    @DisplayName("looksLikeText() 文本内容探测测试")
    class LooksLikeTextTest {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {
                "Hello, World!",
                "Line1\nLine2\rLine3\tTabbed",
                "你好，世界！",
                "{\"name\": \"测试\", \"value\": 123}",
                "<html><body><h1>标题</h1></body></html>"
        })
        @DisplayName("空内容、含换行制表符的 ASCII 文本和 UTF-8 中文视为文本")
        void text_shouldReturnTrue(String text) {
            byte[] data = text == null ? null : text.getBytes(StandardCharsets.UTF_8);

            assertThat(MediaTypeUtils.looksLikeText(data)).isTrue();
        }

        @ParameterizedTest(name = "100 字节中 {0} 个不可打印字符 -> {1}")
        @CsvSource({"4, true", "5, true", "6, false", "100, false"})
        @DisplayName("不可打印字符不超过 5% 时视为文本")
        void nonPrintableRatio_decidesText(int nonPrintableCount, boolean expected) {
            byte[] data = new byte[100];
            Arrays.fill(data, (byte) 'A');
            for (int i = 0; i < nonPrintableCount; i++) {
                data[100 - nonPrintableCount + i] = (byte) (i % 8);
            }

            assertThat(MediaTypeUtils.looksLikeText(data)).isEqualTo(expected);
        }

        @Test
        @DisplayName("PNG 文件头应返回 false")
        void pngHeader_shouldReturnFalse() {
            byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

            assertThat(MediaTypeUtils.looksLikeText(pngHeader)).isFalse();
        }

    }

    private static MediaType parse(String mediaType) {
        return mediaType == null ? null : MediaType.parseMediaType(mediaType);
    }

}