package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ActiveContentFileUtils} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("ActiveContentFileUtils 单元测试")
class ActiveContentFileUtilsTest {

    @Nested
    @DisplayName("可渲染文档判定")
    class RenderableHtmlTest {

        @Test
        @DisplayName("html/htm/xhtml 后缀判定为可渲染文档")
        void isRenderableHtml_htmlFamily_shouldReturnTrue() {
            assertTrue(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("evil.html")));
            assertTrue(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("evil.htm")));
            assertTrue(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("evil.xhtml")));
        }

        @Test
        @DisplayName("svg/txt/无后缀/空值不判定为可渲染文档")
        void isRenderableHtml_otherTypes_shouldReturnFalse() {
            assertFalse(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("icon.svg")));
            assertFalse(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("readme.txt")));
            assertFalse(ActiveContentFileUtils.isRenderableHtml(mediaTypeOf("no-extension")));
            assertFalse(ActiveContentFileUtils.isRenderableHtml(null));
        }

        @Test
        @DisplayName("带参数的 text/html MIME 判定为可渲染文档")
        void isRenderableHtml_mediaTypeWithParameter_shouldReturnTrue() {
            assertTrue(ActiveContentFileUtils.isRenderableHtml(MediaType.parseMediaType("text/html;charset=UTF-8")));
        }

    }

    @Nested
    @DisplayName("SVG 判定")
    class SvgTest {

        @Test
        @DisplayName("svg 后缀判定为 SVG")
        void isSvg_svgFile_shouldReturnTrue() {
            assertTrue(ActiveContentFileUtils.isSvg(mediaTypeOf("icon.svg")));
        }

        @Test
        @DisplayName("html/空值不判定为 SVG")
        void isSvg_otherTypes_shouldReturnFalse() {
            assertFalse(ActiveContentFileUtils.isSvg(mediaTypeOf("evil.html")));
            assertFalse(ActiveContentFileUtils.isSvg(null));
        }

    }

    @Nested
    @DisplayName("可执行内容判定")
    class ActiveContentTest {

        @Test
        @DisplayName("html/svg 判定为可执行内容")
        void isActiveContent_htmlAndSvg_shouldReturnTrue() {
            assertTrue(ActiveContentFileUtils.isActiveContent("evil.html"));
            assertTrue(ActiveContentFileUtils.isActiveContent("icon.svg"));
        }

        @Test
        @DisplayName("普通文本/二进制/空值不判定为可执行内容")
        void isActiveContent_otherTypes_shouldReturnFalse() {
            assertFalse(ActiveContentFileUtils.isActiveContent("readme.txt"));
            assertFalse(ActiveContentFileUtils.isActiveContent("data.bin"));
            assertFalse(ActiveContentFileUtils.isActiveContent(null));
        }

    }

    private static MediaType mediaTypeOf(String fileName) {
        return MediaTypeFactory.getMediaType(fileName).orElse(MediaType.APPLICATION_OCTET_STREAM);
    }

}