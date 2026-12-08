package im.zhaojun.zfile.module.link.service;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * WechatBrowserGuideService 测试
 *
 * @author zhaojun
 */
@DisplayName("微信下载引导服务测试")
class WechatBrowserGuideServiceTest {

    private static final String WECHAT_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 "
                    + "MicroMessenger/8.0.30(0x18001e2f) NetType/WIFI Language/zh_CN";

    private static final String CHROME_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private static final String HTML_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8";

    private static final String IMAGE_ACCEPT = "image/avif,image/webp,image/apng,*/*;q=0.8";

    private final WechatBrowserGuideService service = new WechatBrowserGuideService();

    private HttpServletRequest mockRequest(String ua, String accept, String wxguide) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn(ua);
        when(request.getHeader(HttpHeaders.ACCEPT)).thenReturn(accept);
        when(request.getParameter(WechatBrowserGuideService.GUIDE_BYPASS_PARAM)).thenReturn(wxguide);
        return request;
    }

    @Nested
    @DisplayName("shouldInterceptForWechat 拦截判定")
    class ShouldInterceptTest {

        @Test
        @DisplayName("微信 UA + 顶层 HTML 导航 -> 拦截")
        void shouldIntercept_wechatHtmlNavigation() {
            assertTrue(service.shouldInterceptForWechat(mockRequest(WECHAT_UA, HTML_ACCEPT, null)));
        }

        @Test
        @DisplayName("微信 UA + 内嵌图片资源请求 -> 不拦截")
        void shouldNotIntercept_wechatImageRequest() {
            assertFalse(service.shouldInterceptForWechat(mockRequest(WECHAT_UA, IMAGE_ACCEPT, null)));
        }

        @Test
        @DisplayName("非微信 UA + HTML 导航 -> 不拦截")
        void shouldNotIntercept_nonWechat() {
            assertFalse(service.shouldInterceptForWechat(mockRequest(CHROME_UA, HTML_ACCEPT, null)));
        }

        @Test
        @DisplayName("微信 UA + 已带 wxguide 参数(回环保护) -> 不拦截")
        void shouldNotIntercept_bypassParamPresent() {
            assertFalse(service.shouldInterceptForWechat(mockRequest(WECHAT_UA, HTML_ACCEPT, "1")));
        }

        @Test
        @DisplayName("UA 为空 -> 不拦截")
        void shouldNotIntercept_nullUserAgent() {
            assertFalse(service.shouldInterceptForWechat(mockRequest(null, HTML_ACCEPT, null)));
        }

        @Test
        @DisplayName("request 为空 -> 不拦截")
        void shouldNotIntercept_nullRequest() {
            assertFalse(service.shouldInterceptForWechat(null));
        }

    }

    @Nested
    @DisplayName("buildGuideResponse 引导页构造")
    class BuildGuideResponseTest {

        @Test
        @DisplayName("返回 text/html;charset=UTF-8 引导页")
        void buildGuideResponse_contentTypeHtml() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/d/local/file.zip");
            when(request.getQueryString()).thenReturn(null);

            ResponseEntity<String> response = service.buildGuideResponse(request, true);
            MediaType contentType = response.getHeaders().getContentType();

            assertNotNull(contentType);
            assertTrue(contentType.isCompatibleWith(MediaType.TEXT_HTML));
            assertEquals("UTF-8", contentType.getCharset().name());
        }

        @Test
        @DisplayName("引导页 data-url 含原始相对路径")
        void buildGuideResponse_containsRelativeUrl() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/d/local/file.zip");
            when(request.getQueryString()).thenReturn(null);

            String body = service.buildGuideResponse(request, true).getBody();

            assertNotNull(body);
            assertTrue(body.contains("data-url=\"/d/local/file.zip\""));
        }

        @Test
        @DisplayName("带 query 时 & 转义为 &amp;")
        void buildGuideResponse_escapesQueryAmpersand() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/s/abc");
            when(request.getQueryString()).thenReturn("x=1&y=2");

            String body = service.buildGuideResponse(request, false).getBody();

            assertNotNull(body);
            assertTrue(body.contains("data-url=\"/s/abc?x=1&amp;y=2\""));
        }

        @Test
        @DisplayName("恶意 URL 被转义, 不产生可执行注入")
        void buildGuideResponse_escapesXssPayload() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/d/local/evil\"><script>alert(1)</script>");
            when(request.getQueryString()).thenReturn(null);

            String body = service.buildGuideResponse(request, true).getBody();

            assertNotNull(body);
            // 原始可执行片段不应出现
            assertFalse(body.contains("\"><script>alert(1)</script>"));
            // 应为转义后的形态
            assertTrue(body.contains("&lt;script&gt;"));
        }

        @Test
        @DisplayName("直链 showFileName=true -> data-showname=\"1\"")
        void buildGuideResponse_directLinkShowsFileName() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/d/local/file.zip");
            when(request.getQueryString()).thenReturn(null);

            String body = service.buildGuideResponse(request, true).getBody();

            assertNotNull(body);
            assertTrue(body.contains("data-showname=\"1\""));
        }

        @Test
        @DisplayName("短链 showFileName=false -> data-showname=\"\" 隐藏文件框")
        void buildGuideResponse_shortLinkHidesFileName() {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRequestURI()).thenReturn("/s/abc");
            when(request.getQueryString()).thenReturn(null);

            String body = service.buildGuideResponse(request, false).getBody();

            assertNotNull(body);
            assertTrue(body.contains("data-showname=\"\""));
        }

    }

}