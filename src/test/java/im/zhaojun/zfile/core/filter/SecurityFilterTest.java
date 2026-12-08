package im.zhaojun.zfile.core.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * SecurityFilter 单元测试
 *
 * @author zhaojun
 */
@DisplayName("SecurityFilter 安全过滤器测试")
class SecurityFilterTest {

    private SecurityFilter securityFilter;

    private HttpServletRequest request;

    private HttpServletResponse response;

    private FilterChain filterChain;

    private StringWriter responseWriter;

    @BeforeEach
    void setUp() throws Exception {
        securityFilter = new SecurityFilter();

        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        filterChain = mock(FilterChain.class);

        responseWriter = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));
    }

    private void initFilterWithConfig(String ipBlocklist, String uaBlocklist) {
        securityFilter.updateBlocklists(toLines(ipBlocklist), toLines(uaBlocklist));
    }

    private List<String> toLines(String blocklist) {
        if (blocklist == null || blocklist.isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.asList(blocklist.split("\n"));
    }

    @Nested
    @DisplayName("IP 黑名单测试")
    class IpBlocklistTest {

        @Test
        @DisplayName("精确匹配 IP 应被拦截")
        void exactIpMatch_shouldBlock() throws Exception {
            initFilterWithConfig("192.168.1.100", null);
            when(request.getRemoteAddr()).thenReturn("192.168.1.100");

            securityFilter.doFilter(request, response, filterChain);

            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
            verify(response).setContentType(MediaType.TEXT_PLAIN_VALUE);
            verify(response).setCharacterEncoding(StandardCharsets.UTF_8.name());
            assertEquals("Access Denied", responseWriter.toString());
            verify(filterChain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("IP 段匹配 (CIDR) 应被拦截")
        void cidrMatch_shouldBlock() throws Exception {
            initFilterWithConfig("192.168.1.0/24", null);
            when(request.getRemoteAddr()).thenReturn("192.168.1.50");

            securityFilter.doFilter(request, response, filterChain);

            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("不在黑名单的 IP 应放行")
        void nonMatchingIp_shouldPass() throws Exception {
            initFilterWithConfig("192.168.1.100", null);
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Mozilla/5.0");

            securityFilter.doFilter(request, response, filterChain);

            verify(response, never()).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain).doFilter(request, response);
        }

        @ParameterizedTest
        @ValueSource(strings = {"192.168.1.1", "10.0.0.1", "172.16.100.50"})
        @DisplayName("多行 IP 黑名单的每一行都应生效")
        void multiLineIpBlocklist_shouldBlockEveryEntry(String remoteAddr) throws Exception {
            initFilterWithConfig("192.168.1.1\n10.0.0.1\n172.16.0.0/16", null);
            when(request.getRemoteAddr()).thenReturn(remoteAddr);

            securityFilter.doFilter(request, response, filterChain);

            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain, never()).doFilter(any(), any());
        }

    }

    @Nested
    @DisplayName("User-Agent 黑名单测试")
    class UaBlocklistTest {

        @Test
        @DisplayName("精确匹配 UA 应被拦截")
        void exactUaMatch_shouldBlock() throws Exception {
            initFilterWithConfig(null, "curl/*");
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("curl/7.68.0");

            securityFilter.doFilter(request, response, filterChain);

            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain, never()).doFilter(any(), any());
        }

        @Test
        @DisplayName("通配符匹配 UA 应被拦截")
        void wildcardUaMatch_shouldBlock() throws Exception {
            initFilterWithConfig(null, "*bot*");
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Googlebot/2.1");

            securityFilter.doFilter(request, response, filterChain);

            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
        }

        @Test
        @DisplayName("不在黑名单的 UA 应放行")
        void nonMatchingUa_shouldPass() throws Exception {
            initFilterWithConfig(null, "*bot*");
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Mozilla/5.0 (Windows NT 10.0)");

            securityFilter.doFilter(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
        }

    }

    @Nested
    @DisplayName("配置缓存测试")
    class CacheTest {

        @Test
        @DisplayName("推送新黑名单应刷新缓存")
        void updateBlocklists_shouldRefreshCache() throws Exception {
            // 初始配置：无黑名单
            initFilterWithConfig(null, null);
            when(request.getRemoteAddr()).thenReturn("192.168.1.100");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Mozilla/5.0");

            // 初始请求应该放行
            securityFilter.doFilter(request, response, filterChain);
            verify(filterChain).doFilter(request, response);

            // 模拟配置模块推送新黑名单
            securityFilter.updateBlocklists(List.of("192.168.1.100"), null);

            // 重置 mock
            reset(response, filterChain);
            responseWriter = new StringWriter();
            when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));

            // 同一 IP 现在应该被拦截
            securityFilter.doFilter(request, response, filterChain);
            verify(response).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain, never()).doFilter(any(), any());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("空或 null 黑名单配置应放行所有请求")
        void emptyOrNullBlocklist_shouldPassAll(String blocklist) throws Exception {
            initFilterWithConfig(blocklist, blocklist);
            when(request.getRemoteAddr()).thenReturn("192.168.1.100");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("curl/7.68.0");

            securityFilter.doFilter(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
        }

    }

    @Nested
    @DisplayName("边界情况测试")
    class EdgeCaseTest {

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("空或 null User-Agent 应放行")
        void emptyOrNullUserAgent_shouldPass(String userAgent) throws Exception {
            initFilterWithConfig(null, "*bot*");
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn(userAgent);

            securityFilter.doFilter(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
        }

        @Test
        @DisplayName("IP 和 UA 同时命中黑名单时，IP 优先拦截")
        void bothBlocked_ipTakesPrecedence() throws Exception {
            initFilterWithConfig("192.168.1.100", "*bot*");
            when(request.getRemoteAddr()).thenReturn("192.168.1.100");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Googlebot/2.1");

            securityFilter.doFilter(request, response, filterChain);

            // 只应调用一次 setStatus (IP 拦截后立即返回)
            verify(response, times(1)).setStatus(HttpStatus.FORBIDDEN.value());
            verify(filterChain, never()).doFilter(any(), any());
        }

    }

    @Nested
    @DisplayName("响应格式测试")
    class ResponseFormatTest {

        @Test
        @DisplayName("拦截响应不应泄露 IP 信息")
        void blockedResponse_shouldNotLeakIp() throws Exception {
            initFilterWithConfig("192.168.1.100", null);
            when(request.getRemoteAddr()).thenReturn("192.168.1.100");

            securityFilter.doFilter(request, response, filterChain);

            String responseBody = responseWriter.toString();
            assertFalse(responseBody.contains("192.168.1.100"));
        }

        @Test
        @DisplayName("拦截响应不应泄露 UA 信息")
        void blockedResponse_shouldNotLeakUa() throws Exception {
            initFilterWithConfig(null, "*bot*");
            when(request.getRemoteAddr()).thenReturn("10.0.0.1");
            when(request.getHeader(HttpHeaders.USER_AGENT)).thenReturn("Googlebot/2.1");

            securityFilter.doFilter(request, response, filterChain);

            String responseBody = responseWriter.toString();
            assertFalse(responseBody.contains("Googlebot"));
            assertEquals("Access Denied", responseBody);
        }

    }

}