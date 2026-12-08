package im.zhaojun.zfile.core.filter;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("静态资源缓存控制过滤器测试")
class StaticResourceCacheControlFilterTest {

    private static final String NO_CACHE = "no-cache";

    private static final String IMMUTABLE = "max-age=31536000, immutable";

    private final StaticResourceCacheControlFilter filter = new StaticResourceCacheControlFilter();

    @Nested
    @DisplayName("缓存策略")
    class CachePolicyTest {

        @ParameterizedTest
        @ValueSource(strings = {
                "/index.html",
                "/zfile.config.json",
                "/sw.js",
                "/manifest.webmanifest",
                "/zfile/index.html",
                "/zfile/zfile.config.json"
        })
        @DisplayName("无哈希入口文件每次回源验证")
        void doFilter_entryFileUsesNoCache(String requestUri) throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", requestUri);
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain filterChain = mock(FilterChain.class);

            filter.doFilter(request, response, filterChain);

            assertEquals(NO_CACHE, response.getHeader(HttpHeaders.CACHE_CONTROL));
            verify(filterChain).doFilter(request, response);
        }

        @Test
        @DisplayName("带内容哈希的资源使用长期缓存")
        void doFilter_hashedAssetUsesImmutableCache() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/assets/index-BafDiwgT.js");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain filterChain = mock(FilterChain.class);

            filter.doFilter(request, response, filterChain);

            assertEquals(IMMUTABLE, response.getHeader(HttpHeaders.CACHE_CONTROL));
            verify(filterChain).doFilter(request, response);
        }

    }

}