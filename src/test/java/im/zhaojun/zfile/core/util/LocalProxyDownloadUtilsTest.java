package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * LocalProxyDownloadUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("LocalProxyDownloadUtils 工具类测试")
class LocalProxyDownloadUtilsTest {

    @Nested
    @DisplayName("resolveSameOriginProxyDispatchPath 方法测试")
    class ResolveSameOriginProxyDispatchPathTest {

        @Test
        @DisplayName("同源绝对代理下载地址解析成功")
        void resolveSameOriginProxyDispatchPath_sameOriginProxyDownloadUrl() {
            String result = LocalProxyDownloadUtils.resolveSameOriginProxyDispatchPath(
                    "https://demo.zfile.com/pd/local/docs/file.txt?signature=abc",
                    "https://demo.zfile.com"
            );

            assertEquals("/pd/local/docs/file.txt?signature=abc", result);
        }

        @Test
        @DisplayName("非同源代理下载地址返回空")
        void resolveSameOriginProxyDispatchPath_differentOrigin() {
            String result = LocalProxyDownloadUtils.resolveSameOriginProxyDispatchPath(
                    "https://other.example.com/pd/local/docs/file.txt?signature=abc",
                    "https://demo.zfile.com"
            );

            assertNull(result);
        }

        @Test
        @DisplayName("相对路径代理下载地址返回空")
        void resolveSameOriginProxyDispatchPath_relativeProxyDownloadUrl() {
            String result = LocalProxyDownloadUtils.resolveSameOriginProxyDispatchPath(
                    "/pd/local/docs/file.txt?signature=abc",
                    "https://demo.zfile.com"
            );

            assertNull(result);
        }

    }

    @Nested
    @DisplayName("appendQueryParamIfAbsent 方法测试")
    class AppendQueryParamIfAbsentTest {

        @Test
        @DisplayName("参数不存在时追加查询参数")
        void appendQueryParamIfAbsent_appendParam() {
            String result = LocalProxyDownloadUtils.appendQueryParamIfAbsent(
                    "https://demo.zfile.com/pd/local/docs/file.txt?signature=abc",
                    "_logged",
                    "1"
            );

            assertEquals("https://demo.zfile.com/pd/local/docs/file.txt?signature=abc&_logged=1", result);
        }

        @Test
        @DisplayName("参数已存在时保持原值")
        void appendQueryParamIfAbsent_keepOriginalUrl() {
            String result = LocalProxyDownloadUtils.appendQueryParamIfAbsent(
                    "https://demo.zfile.com/pd/local/docs/file.txt?signature=abc&_logged=1",
                    "_logged",
                    "1"
            );

            assertEquals("https://demo.zfile.com/pd/local/docs/file.txt?signature=abc&_logged=1", result);
        }

    }

    @Nested
    @DisplayName("resolveDispatchPath 方法测试")
    class ResolveDispatchPathTest {

        @Test
        @DisplayName("相对代理路径直接返回")
        void resolveDispatchPath_relativeProxyPathPassthrough() {
            String result = LocalProxyDownloadUtils.resolveDispatchPath(
                    "/pd/local/docs/file.txt?signature=abc",
                    "https://demo.zfile.com"
            );

            assertEquals("/pd/local/docs/file.txt?signature=abc", result);
        }

        @Test
        @DisplayName("同源绝对代理下载地址解析为本地路径")
        void resolveDispatchPath_sameOriginAbsoluteUrl() {
            String result = LocalProxyDownloadUtils.resolveDispatchPath(
                    "https://demo.zfile.com/pd/local/docs/file.txt?signature=abc",
                    "https://demo.zfile.com"
            );

            assertEquals("/pd/local/docs/file.txt?signature=abc", result);
        }

        @Test
        @DisplayName("非同源绝对地址返回空")
        void resolveDispatchPath_differentOriginReturnsNull() {
            String result = LocalProxyDownloadUtils.resolveDispatchPath(
                    "https://other.example.com/pd/local/docs/file.txt",
                    "https://demo.zfile.com"
            );

            assertNull(result);
        }

        @Test
        @DisplayName("非代理路径的相对地址返回空")
        void resolveDispatchPath_nonProxyRelativePathReturnsNull() {
            String result = LocalProxyDownloadUtils.resolveDispatchPath(
                    "/file/docs/file.txt",
                    "https://demo.zfile.com"
            );

            assertNull(result);
        }

    }

}