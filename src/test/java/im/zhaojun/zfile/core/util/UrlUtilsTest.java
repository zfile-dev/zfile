package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UrlUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("UrlUtils 工具类测试")
class UrlUtilsTest {

    @Nested
    @DisplayName("hasScheme 方法测试")
    class HasSchemeTest {

        @Test
        @DisplayName("判断是否包含协议 - http")
        void hasScheme_http() {
            assertTrue(UrlUtils.hasScheme("http://example.com"));
        }

        @Test
        @DisplayName("判断是否包含协议 - https")
        void hasScheme_https() {
            assertTrue(UrlUtils.hasScheme("https://example.com"));
        }

        @Test
        @DisplayName("判断是否包含协议 - 协议名大写")
        void hasScheme_upperCase() {
            assertTrue(UrlUtils.hasScheme("HTTP://example.com"));
            assertTrue(UrlUtils.hasScheme("Https://example.com"));
        }

        @Test
        @DisplayName("判断是否包含协议 - 无协议")
        void hasScheme_noScheme() {
            assertFalse(UrlUtils.hasScheme("example.com"));
            assertFalse(UrlUtils.hasScheme("/path/to/file"));
        }

    }

    @Nested
    @DisplayName("parseHttpUri 方法测试")
    class ParseHttpUriTest {

        @ParameterizedTest
        @ValueSource(strings = {"http://example.com", "HTTPS://example.com:8443/path?q=1"})
        @DisplayName("带主机名的 http/https 地址解析为 URI，协议名不区分大小写")
        void parseHttpUri_httpUrlWithHost(String url) {
            assertEquals(URI.create(url), UrlUtils.parseHttpUri(url));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "ftp://example.com", "http:///path", "example.com/path", "http://exa mple.com",
                " http://example.com"})
        @DisplayName("null、格式无效、非 http/https 协议或缺少主机名时返回 null")
        void parseHttpUri_invalidUrl(String url) {
            assertNull(UrlUtils.parseHttpUri(url));
        }

    }

    @Nested
    @DisplayName("safeHost 方法测试")
    class SafeHostTest {

        @ParameterizedTest
        @CsvSource({
                "http://example.com/path?token=abc, example.com",
                "HTTPS://user:pw@Example.com:8443/p, Example.com",
                "ftp://files.example.com/x, files.example.com"})
        @DisplayName("只返回主机名，不含协议、凭据、端口、路径和 query")
        void safeHost_returnsHostOnly(String url, String host) {
            assertEquals(host, UrlUtils.safeHost(url, "?"));
        }

        @ParameterizedTest
        @CsvSource(nullValues = "null", value = {
                "null, ?",
                "'', -",
                "http://exa mple.com, ?",
                "/relative/path, ''",
                "mailto:admin@example.com, ?"})
        @DisplayName("null、格式无效或没有主机名时返回 fallback")
        void safeHost_withoutHost_returnsFallback(String url, String fallback) {
            assertEquals(fallback, UrlUtils.safeHost(url, fallback));
        }

    }

    @Nested
    @DisplayName("getSchema 方法测试")
    class GetSchemaTest {

        @Test
        @DisplayName("获取协议 - http")
        void getSchema_http() {
            assertEquals("http", UrlUtils.getSchema("http://example.com"));
        }

        @Test
        @DisplayName("获取协议 - https")
        void getSchema_https() {
            assertEquals("https", UrlUtils.getSchema("https://example.com"));
        }

        @Test
        @DisplayName("获取协议 - 大写协议")
        void getSchema_uppercase() {
            assertEquals("http", UrlUtils.getSchema("HTTP://example.com"));
            assertEquals("https", UrlUtils.getSchema("HTTPS://example.com"));
        }

        @Test
        @DisplayName("获取协议 - 无协议默认http")
        void getSchema_noScheme() {
            assertEquals("http", UrlUtils.getSchema("example.com"));
        }

    }

    @Nested
    @DisplayName("removeScheme 方法测试")
    class RemoveSchemeTest {

        @Test
        @DisplayName("移除协议 - http")
        void removeScheme_http() {
            assertEquals("example.com/path", UrlUtils.removeScheme("http://example.com/path"));
        }

        @Test
        @DisplayName("移除协议 - https")
        void removeScheme_https() {
            assertEquals("example.com/path", UrlUtils.removeScheme("https://example.com/path"));
        }

        @Test
        @DisplayName("移除协议 - 大写协议")
        void removeScheme_uppercase() {
            assertEquals("example.com/path", UrlUtils.removeScheme("HTTP://example.com/path"));
            assertEquals("example.com/path", UrlUtils.removeScheme("HTTPS://example.com/path"));
        }

        @Test
        @DisplayName("移除协议 - 无协议")
        void removeScheme_noScheme() {
            assertEquals("example.com/path", UrlUtils.removeScheme("example.com/path"));
        }

    }

    @Nested
    @DisplayName("getDomain 方法测试")
    class GetDomainTest {

        @Test
        @DisplayName("获取域名 - 简单URL")
        void getDomain_simpleUrl() {
            assertEquals("example.com", UrlUtils.getDomain("http://example.com"));
            assertEquals("example.com", UrlUtils.getDomain("https://example.com"));
        }

        @Test
        @DisplayName("获取域名 - 带路径")
        void getDomain_withPath() {
            assertEquals("example.com", UrlUtils.getDomain("http://example.com/path/to/file"));
        }

        @Test
        @DisplayName("获取域名 - 带端口")
        void getDomain_withPort() {
            assertEquals("example.com", UrlUtils.getDomain("http://example.com:8080/path"));
        }

        @Test
        @DisplayName("获取域名 - 空值处理")
        void getDomain_emptyValue() {
            assertNull(UrlUtils.getDomain(null));
            assertNull(UrlUtils.getDomain(""));
        }

    }

}