package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.exception.core.SystemException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 客户端 IP 获取工具测试.
 *
 * @author zhaojun
 */
@DisplayName("客户端 IP 获取工具测试")
class ClientIpUtilsTest {

    @BeforeEach
    void setUp() {
        ClientIpUtils.updateConfig(null, null);
    }

    @AfterEach
    void tearDown() {
        ClientIpUtils.updateConfig(null, null);
    }

    @Nested
    @DisplayName("可信代理识别")
    class TrustedProxyTest {

        @Test
        @DisplayName("request 为空时返回 null")
        void getClientIp_nullRequest_shouldReturnNull() {
            assertNull(ClientIpUtils.getClientIp((HttpServletRequest) null));
            assertThrows(SystemException.class,
                    () -> ClientIpUtils.getRequiredClientIp((HttpServletRequest) null));
        }

        @Test
        @DisplayName("TCP 对端不可信时忽略客户端 IP 请求头")
        void getClientIp_untrustedProxy_shouldUseRemoteAddress() {
            ClientIpUtils.updateConfig("X-Forwarded-For", "10.0.0.0/8");
            HttpServletRequest request = request("203.0.113.10", "X-Forwarded-For", "198.51.100.8");

            ClientIpUtils.ClientIpInspection inspection = ClientIpUtils.inspect(request);

            assertFalse(inspection.trustedProxy());
            assertEquals("203.0.113.10", inspection.clientIp());
            assertEquals("198.51.100.8", inspection.forwardedAddress());
        }

        @Test
        @DisplayName("TCP 对端可信时按配置顺序读取请求头")
        void getClientIp_trustedProxy_shouldUseConfiguredHeader() {
            ClientIpUtils.updateConfig("CF-Connecting-IP\nX-Forwarded-For", "10.0.0.0/8");
            HttpServletRequest request = request("10.0.0.5", "X-Forwarded-For", "198.51.100.8, 10.0.0.5");

            ClientIpUtils.ClientIpInspection inspection = ClientIpUtils.inspect(request);

            assertTrue(inspection.trustedProxy());
            assertEquals("198.51.100.8", inspection.clientIp());
            assertEquals("X-Forwarded-For", inspection.matchedHeader());
            assertFalse(inspection.headers().get(0).present());
            assertTrue(inspection.headers().get(1).selected());
        }

        @Test
        @DisplayName("转发链从右向左跳过可信代理并忽略客户端伪造前缀")
        void getClientIp_forwardedChain_shouldSelectFirstUntrustedHopFromRight() {
            ClientIpUtils.updateConfig("X-Forwarded-For", "10.0.0.0/8");
            HttpServletRequest request = request(
                    "10.0.0.5", "X-Forwarded-For", "192.0.2.66, 198.51.100.8, 10.0.0.4");

            assertEquals("198.51.100.8", ClientIpUtils.getClientIp(request));
        }

        @Test
        @DisplayName("可信代理未提供有效请求头时使用 TCP 对端地址")
        void getRequiredClientIp_trustedProxyWithoutHeader_shouldUseRemoteAddress() {
            ClientIpUtils.updateConfig("X-Forwarded-For", "10.0.0.0/8");
            HttpServletRequest request = request("10.0.0.5", "X-Forwarded-For", "unknown");

            assertEquals("10.0.0.5", ClientIpUtils.getClientIp(request));
            assertEquals("10.0.0.5", ClientIpUtils.getRequiredClientIp(request));
        }

        @Test
        @DisplayName("IPv6 CIDR 可识别可信代理")
        void getClientIp_ipv6TrustedProxy_shouldUseConfiguredHeader() {
            ClientIpUtils.updateConfig("X-Real-IP", "2001:db8::/32");
            HttpServletRequest request = request("2001:db8::12", "X-Real-IP", "2001:4860:4860::8888");

            assertEquals("2001:4860:4860:0:0:0:0:8888", ClientIpUtils.getClientIp(request));
        }

    }

    @Nested
    @DisplayName("推荐配置")
    class RecommendedConfigTest {

        @ParameterizedTest
        @ValueSource(strings = {"127.0.0.1", "::1", "10.1.2.3", "172.17.0.1", "192.168.1.10", "100.100.1.1",
                "169.254.10.1", "fd12::5", "fe80::1"})
        @DisplayName("本机、内网和链路本地的反向代理转发的 IP 被采用")
        void recommended_localProxy_shouldUseForwardedAddress(String proxyAddress) {
            useRecommendedConfig();
            HttpServletRequest request = request(proxyAddress, "X-Forwarded-For", "203.0.113.9");

            assertEquals("203.0.113.9", ClientIpUtils.getClientIp(request));
        }

        @ParameterizedTest
        @CsvSource({"198.51.100.20, 198.51.100.20", "2001:db8::20, 2001:db8:0:0:0:0:0:20"})
        @DisplayName("公网直连时忽略客户端自带的转发请求头")
        void recommended_publicPeer_shouldIgnoreSpoofedHeader(String publicAddress, String expectedClientIp) {
            useRecommendedConfig();
            HttpServletRequest request = request(publicAddress, "X-Forwarded-For", "203.0.113.9");

            assertEquals(expectedClientIp, ClientIpUtils.getClientIp(request));
        }

        @Test
        @DisplayName("经内网代理转发时不采信客户端自带的 CF-Connecting-IP")
        void recommended_cdnHeaderThroughLocalProxy_shouldBeIgnored() {
            useRecommendedConfig();
            HttpServletRequest request = request("172.17.0.1", "X-Forwarded-For", "203.0.113.9");
            when(request.getHeader("CF-Connecting-IP")).thenReturn("192.0.2.66");

            assertEquals("203.0.113.9", ClientIpUtils.getClientIp(request));
        }

        @ParameterizedTest
        @CsvSource(value = {"172.64.1.1;203.0.113.9", "127.0.0.1;203.0.113.9, 172.64.1.1"}, delimiter = ';')
        @DisplayName("加入 Cloudflare 网段后，直接回源和经本机代理回源都识别到 Cloudflare 之前的客户端")
        void cloudflarePreset_shouldSkipCloudflareHop(String peer, String forwardedFor) {
            ClientIpUtils.updateConfig(ClientIpUtils.RECOMMENDED_HEADERS,
                    ClientIpUtils.RECOMMENDED_TRUSTED_PROXY_CIDRS + "\n" + ClientIpUtils.CLOUDFLARE_TRUSTED_PROXY_CIDRS);
            HttpServletRequest request = request(peer, "X-Forwarded-For", forwardedFor);

            assertEquals("203.0.113.9", ClientIpUtils.getClientIp(request));
        }

        private void useRecommendedConfig() {
            ClientIpUtils.updateConfig(ClientIpUtils.RECOMMENDED_HEADERS, ClientIpUtils.RECOMMENDED_TRUSTED_PROXY_CIDRS);
        }

    }

    @Nested
    @DisplayName("配置校验")
    class ConfigValidationTest {

        @Test
        @DisplayName("历史默认请求头展开为完整显式列表")
        void normalizeConfiguredHeaders_legacyDefault_shouldAppendPreviouslyImplicitHeaders() {
            String normalized = ClientIpUtils.normalizeConfiguredHeaders(
                    "CF-Connecting-IP\nEO-Connecting-IP\nTrue-Client-IP");

            assertEquals(String.join("\n",
                    "CF-Connecting-IP",
                    "EO-Connecting-IP",
                    "True-Client-IP",
                    "X-Forwarded-For",
                    "X-Real-IP",
                    "Proxy-Client-IP",
                    "WL-Proxy-Client-IP",
                    "HTTP_CLIENT_IP",
                    "HTTP_X_FORWARDED_FOR"), normalized);
        }

        @Test
        @DisplayName("IP 与 CIDR 格式校验不触发域名解析")
        void isValidIpRule_shouldAcceptLiteralIpAndCidrOnly() {
            assertTrue(ClientIpUtils.isValidIpRule("192.168.1.0/24"));
            assertTrue(ClientIpUtils.isValidIpRule("2001:db8::/32"));
            assertFalse(ClientIpUtils.isValidIpRule("localhost"));
            assertFalse(ClientIpUtils.isValidIpRule("192.168.1.0/33"));
        }

    }

    private HttpServletRequest request(String remoteAddress, String headerName, String headerValue) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(remoteAddress);
        when(request.getHeader(headerName)).thenReturn(headerValue);
        return request;
    }

}