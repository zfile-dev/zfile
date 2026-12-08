package im.zhaojun.zfile.core.net.ssrf;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.extern.slf4j.Slf4j;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;

/**
 * 出站地址守卫，阻止服务端请求指向内网或保留地址，用于 SSRF 防护。
 *
 * <p>仅允许 http/https 协议；主机解析出的全部地址逐一判定，任一命中回环、私网、
 * 链路本地（含云元数据 169.254.0.0/16）、站点本地、组播或未指定地址即拒绝。
 * 解析失败的域名一律拒绝，避免校验漏过但请求层用别的方式再次解析成功。</p>
 *
 * <p>URL 级校验与连接建立之间存在解析时间差，恶意域名可在两次解析中返回不同结果
 * （DNS Rebinding），需要完整防护的链路应同时在 HTTP 客户端上配置 {@link GuardedDnsResolver}。</p>
 */
@Slf4j
public final class OutboundUrlGuard {

    /**
     * 使用系统 DNS 解析的默认实例。
     */
    public static final OutboundUrlGuard DEFAULT = new OutboundUrlGuard(InetAddress::getAllByName);

    private final HostResolver hostResolver;

    public OutboundUrlGuard(HostResolver hostResolver) {
        this.hostResolver = hostResolver;
    }

    /**
     * 校验字符串形式的出站地址。
     *
     * @param   url
     *          待校验地址
     * @throws  BizException
     *          地址为空、格式无效、协议非 http(s)、携带用户信息、无法解析或指向内网/保留地址时抛出
     */
    public void assertHttpUrlAllowed(String url) {
        if (url == null || url.isBlank()) {
            throw reject("目标地址为空或格式无效");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw reject("目标地址为空或格式无效");
        }
        assertUriAllowed(uri);
    }

    /**
     * 校验已解析的 URI，供重定向拦截器等持有 URI 的调用方使用。
     *
     * @param   uri
     *          待校验 URI
     */
    public void assertUriAllowed(URI uri) {
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw reject("仅支持 http(s) 协议的地址");
        }
        // userinfo 可构造 "http://内网地址@公网域名/" 形式的解析歧义，统一拒绝而非剥离，
        // 避免校验对象与实际请求对象不一致
        if (uri.getUserInfo() != null) {
            throw reject("目标地址不允许携带用户信息");
        }
        // 非 ASCII 主机名（未转 punycode）等场景 getHost 返回 null，按无效地址拒绝
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw reject("目标地址缺少有效主机名");
        }
        InetAddress[] addresses;
        try {
            addresses = hostResolver.resolve(host);
        } catch (UnknownHostException | SecurityException e) {
            throw reject("目标地址无法解析");
        }
        if (addresses == null || addresses.length == 0) {
            throw reject("目标地址无法解析");
        }
        for (InetAddress address : addresses) {
            assertAddressAllowed(address);
        }
    }

    /**
     * 校验单个解析结果地址。
     *
     * @param   address
     *          待校验地址
     */
    public void assertAddressAllowed(InetAddress address) {
        if (isForbidden(address)) {
            log.warn("出站地址校验拒绝, address: {}", address.getHostAddress());
            throw reject("目标地址指向内网或保留地址，不允许访问");
        }
    }

    private static boolean isForbidden(InetAddress address) {
        byte[] ipv4 = toIpv4Bytes(address);
        if (ipv4 != null) {
            return isForbiddenIpv4(ipv4);
        }
        return address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress();
    }

    /**
     * 提取 IPv4 字节：直接 IPv4 原样返回；::ffff:a.b.c.d（mapped）与 ::a.b.c.d（compatible）
     * 形式的 IPv6 提取内嵌部分按 IPv4 规则判定；其余纯 IPv6 返回 null。
     */
    private static byte[] toIpv4Bytes(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return bytes;
        }
        if (bytes.length != 16) {
            return null;
        }
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return null;
            }
        }
        boolean mappedOrCompatible = (bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff)
                || (bytes[10] == 0 && bytes[11] == 0);
        if (!mappedOrCompatible) {
            return null;
        }
        return new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
    }

    /**
     * IPv4 拒绝清单：0.0.0.0/8 本网络（含未指定地址）、127.0.0.0/8 回环、10.0.0.0/8、
     * 172.16.0.0/12、192.168.0.0/16 私网、169.254.0.0/16 链路本地、224.0.0.0/4 组播。
     */
    private static boolean isForbiddenIpv4(byte[] bytes) {
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        return first == 0
                || first == 10
                || first == 127
                || (first == 169 && second == 254)
                || (first == 172 && (second & 0xf0) == 16)
                || (first == 192 && second == 168)
                || (first & 0xf0) == 224;
    }

    private static BizException reject(String message) {
        return new BizException(ErrorCode.BIZ_OUTBOUND_URL_FORBIDDEN, message);
    }

    /**
     * 主机解析函数，生产环境为系统 DNS；测试注入固定结果以避免依赖真实 DNS。
     */
    @FunctionalInterface
    public interface HostResolver {

        InetAddress[] resolve(String host) throws UnknownHostException;

    }

}