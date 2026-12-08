package im.zhaojun.zfile.core.net.ssrf;

import im.zhaojun.zfile.core.exception.core.BizException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * 在连接建立时对 DNS 解析结果执行 {@link OutboundUrlGuard} 校验的 DnsResolver 装饰器。
 *
 * <p>URL 级校验与连接建立之间存在解析时间差，恶意域名可在两次解析中返回不同结果（DNS Rebinding）。
 * 本解析器在每次建立连接前复查解析结果，命中内网或保留地址时中止连接；
 * 因 {@link DnsResolver} 契约只允许抛出 {@link UnknownHostException}，业务异常被包装后由上层按连接失败处理。</p>
 */
public class GuardedDnsResolver implements DnsResolver {

    private final OutboundUrlGuard guard;

    private final DnsResolver delegate;

    public GuardedDnsResolver(OutboundUrlGuard guard) {
        this(guard, new SystemDefaultDnsResolver());
    }

    public GuardedDnsResolver(OutboundUrlGuard guard, DnsResolver delegate) {
        this.guard = guard;
        this.delegate = delegate;
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        InetAddress[] addresses = delegate.resolve(host);
        if (addresses == null) {
            return null;
        }
        for (InetAddress address : addresses) {
            try {
                guard.assertAddressAllowed(address);
            } catch (BizException e) {
                UnknownHostException wrapped = new UnknownHostException(
                        "拒绝连接到 " + host + ": " + e.getMessage());
                wrapped.initCause(e);
                throw wrapped;
            }
        }
        return addresses;
    }

    @Override
    public String resolveCanonicalHostname(String host) throws UnknownHostException {
        return delegate.resolveCanonicalHostname(host);
    }

}