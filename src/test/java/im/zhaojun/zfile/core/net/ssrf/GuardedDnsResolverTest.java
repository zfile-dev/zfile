package im.zhaojun.zfile.core.net.ssrf;

import org.apache.hc.client5.http.DnsResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * GuardedDnsResolver 连接时地址复查测试。
 *
 * <p>委托解析器注入固定结果，不依赖真实 DNS。</p>
 */
@DisplayName("连接时 DNS 解析守卫测试")
class GuardedDnsResolverTest {

    private final OutboundUrlGuard guard = OutboundUrlGuard.DEFAULT;

    @Test
    @DisplayName("解析结果为公网地址时返回原结果")
    void resolve_publicAddress_shouldReturnDelegateResult() throws Exception {
        InetAddress expected = InetAddress.getByName("203.0.113.10");
        GuardedDnsResolver resolver = new GuardedDnsResolver(guard, stubResolver(expected));

        assertThat(resolver.resolve("idp.example.com")).containsExactly(expected);
    }

    @Test
    @DisplayName("解析结果命中内网地址时中止连接")
    void resolve_internalAddress_shouldReject() throws Exception {
        GuardedDnsResolver resolver = new GuardedDnsResolver(guard,
                stubResolver(InetAddress.getByName("127.0.0.1"), InetAddress.getByName("203.0.113.10")));

        assertThatThrownBy(() -> resolver.resolve("rebinding.example.com"))
                .isInstanceOfSatisfying(UnknownHostException.class,
                        e -> assertThat(e.getMessage()).contains("rebinding.example.com"));
    }

    @Test
    @DisplayName("委托解析失败时原样传播")
    void resolve_delegateFailure_shouldPropagate() {
        DnsResolver failing = new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                throw new UnknownHostException(host);
            }

            @Override
            public String resolveCanonicalHostname(String host) throws UnknownHostException {
                throw new UnknownHostException(host);
            }
        };
        GuardedDnsResolver resolver = new GuardedDnsResolver(guard, failing);

        assertThatThrownBy(() -> resolver.resolve("not-exist.example.com"))
                .isInstanceOf(UnknownHostException.class);
    }

    private DnsResolver stubResolver(InetAddress... addresses) {
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) {
                return addresses;
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };
    }

}