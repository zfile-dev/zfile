package im.zhaojun.zfile.core.net.ssrf;

import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OutboundUrlGuard 出站地址守卫测试。
 *
 * <p>IP 字面量用例使用默认实例，JDK 解析字面量不经过 DNS；域名用例注入固定解析结果，不依赖外网 DNS。</p>
 */
@DisplayName("出站地址守卫测试")
class OutboundUrlGuardTest {

    private final OutboundUrlGuard guard = OutboundUrlGuard.DEFAULT;

    @Nested
    @DisplayName("放行场景")
    class AllowedTest {

        @ParameterizedTest(name = "{0} 应放行")
        @ValueSource(strings = {
                "https://203.0.113.10/.well-known/openid-configuration",
                // http 协议不拦截，内网 IdP 常用 http，由地址判定兜底
                "http://203.0.113.10:8080/realms/master",
                "https://203.0.113.10/path?query=1#fragment",
                // 私网段边界之外
                "http://11.0.0.1/",
                "http://172.15.0.1/",
                "http://172.32.0.1/",
                "http://192.167.0.1/",
                "http://169.253.0.1/",
                "http://126.255.255.255/",
                "http://223.255.255.255/"
        })
        void publicAddress_shouldPass(String url) {
            assertThatCode(() -> guard.assertHttpUrlAllowed(url)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("域名解析结果全部为公网地址时放行")
        void domainResolvingToPublic_shouldPass() {
            OutboundUrlGuard stubGuard = new OutboundUrlGuard(host -> new InetAddress[]{
                    InetAddress.getByName("203.0.113.10"), InetAddress.getByName("2001:db8::1")
            });

            assertThatCode(() -> stubGuard.assertHttpUrlAllowed("https://idp.example.com/"))
                    .doesNotThrowAnyException();
        }

    }

    @Nested
    @DisplayName("内网与保留地址拒绝")
    class ForbiddenAddressTest {

        @ParameterizedTest(name = "{0} 应拒绝")
        @ValueSource(strings = {
                "http://127.0.0.1/",
                "http://127.0.0.1:8080/admin",
                "https://127.255.0.1/",
                "http://10.0.0.1/",
                "http://10.255.255.255/",
                "http://172.16.0.1/",
                "http://172.31.255.255/",
                "http://192.168.0.1/",
                "http://192.168.255.255/",
                // 链路本地，含云元数据
                "http://169.254.169.254/latest/meta-data",
                // 未指定地址
                "http://0.0.0.0/",
                // 组播
                "http://224.0.0.1/",
                "http://239.255.255.250/",
                // 十进制形式回环，JDK 直接按字面量解析
                "http://2130706433/",
                "http://[::1]/",
                "http://[::]/",
                "http://[fe80::1]/",
                "http://[fec0::1]/",
                "http://[ff02::1]/",
                // IPv4-mapped IPv6，点分与十六进制两种写法
                "http://[::ffff:127.0.0.1]/",
                "http://[::ffff:7f00:1]/",
                "http://[::ffff:169.254.169.254]/",
                // IPv4-compatible IPv6
                "http://[::127.0.0.1]/"
        })
        void internalAddress_shouldReject(String url) {
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed(url))
                    .isInstanceOfSatisfying(BizException.class,
                            e -> assertThat(e.getCode()).isEqualTo("43062"));
        }

        @Test
        @DisplayName("域名解析结果任一命中内网地址即拒绝")
        void domainWithAnyInternalAddress_shouldReject() {
            OutboundUrlGuard stubGuard = new OutboundUrlGuard(host -> new InetAddress[]{
                    InetAddress.getByName("203.0.113.10"), InetAddress.getByName("192.168.1.1")
            });

            assertThatThrownBy(() -> stubGuard.assertHttpUrlAllowed("https://idp.example.com/"))
                    .isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("域名解析失败拒绝")
        void domainUnresolvable_shouldReject() {
            OutboundUrlGuard stubGuard = new OutboundUrlGuard(host -> {
                throw new UnknownHostException(host);
            });

            assertThatThrownBy(() -> stubGuard.assertHttpUrlAllowed("https://not-exist.example.com/"))
                    .isInstanceOfSatisfying(BizException.class,
                            e -> assertThat(e.getMessage()).contains("无法解析"));
        }

        @Test
        @DisplayName("域名解析结果为空拒绝")
        void domainResolvingToEmpty_shouldReject() {
            OutboundUrlGuard stubGuard = new OutboundUrlGuard(host -> new InetAddress[0]);

            assertThatThrownBy(() -> stubGuard.assertHttpUrlAllowed("https://empty.example.com/"))
                    .isInstanceOf(BizException.class);
        }

    }

    @Nested
    @DisplayName("格式非法拒绝")
    class MalformedTest {

        @ParameterizedTest(name = "[{index}] 应拒绝")
        @ValueSource(strings = {
                "file:///etc/passwd",
                "gopher://203.0.113.10/",
                "ftp://203.0.113.10/",
                "//203.0.113.10/path",
                "example.com/path",
                "http:///path",
                // 非 ASCII 主机名未转 punycode，URI 无法提取主机
                "http://内部域名/"
        })
        void invalidFormat_shouldReject(String url) {
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed(url))
                    .isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("空地址拒绝")
        void blankUrl_shouldReject() {
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed(null)).isInstanceOf(BizException.class);
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed("")).isInstanceOf(BizException.class);
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed("   ")).isInstanceOf(BizException.class);
        }

        @Test
        @DisplayName("携带用户信息的地址拒绝")
        void userInfo_shouldReject() {
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed("http://user@203.0.113.10/"))
                    .isInstanceOfSatisfying(BizException.class,
                            e -> assertThat(e.getMessage()).contains("用户信息"));
            assertThatThrownBy(() -> guard.assertHttpUrlAllowed("http://127.0.0.1@203.0.113.10/"))
                    .isInstanceOf(BizException.class);
        }

    }

}