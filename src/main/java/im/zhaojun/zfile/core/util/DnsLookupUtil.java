package im.zhaojun.zfile.core.util;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.Nullable;
import org.xbill.DNS.AAAARecord;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.Lookup;
import org.xbill.DNS.Record;
import org.xbill.DNS.ResolverConfig;
import org.xbill.DNS.SimpleResolver;
import org.xbill.DNS.TextParseException;
import org.xbill.DNS.Type;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * DNS 查询工具类，封装 dnsjava 相关能力。
 */
@Slf4j
public class DnsLookupUtil {

    /**
     * DNS 查询超时时间。
     */
    private static final Duration DNS_QUERY_TIMEOUT = Duration.ofSeconds(3);

    private static final int DEFAULT_DNS_PORT = 53;

    private DnsLookupUtil() {
    }

    /**
     * 通过指定 DNS 服务器解析域名。
     *
     * @param   domain
     *          域名
     *
     * @param   dnsServer
     *          DNS 服务器，例如 `223.5.5.5` 或 `223.5.5.5:53`
     *
     * @return  IP 地址数组，失败返回 null
     */
    public static @Nullable String[] resolveByDnsServer(String domain, String dnsServer) {
        if (StrUtil.isBlank(dnsServer)) {
            log.warn("指定 DNS 为空，跳过解析. domain: {}", domain);
            return null;
        }

        try {
            DnsServerConfig dnsServerConfig = parseDnsServerConfig(dnsServer);
            SimpleResolver resolver = new SimpleResolver(dnsServerConfig.host());
            resolver.setPort(dnsServerConfig.port());
            resolver.setTimeout(DNS_QUERY_TIMEOUT);

            String normalizedDomain = normalizeLookupDomain(domain);
            List<String> ips = new ArrayList<>();
            ips.addAll(queryRecords(normalizedDomain, Type.A, resolver));
            ips.addAll(queryRecords(normalizedDomain, Type.AAAA, resolver));
            if (!ips.isEmpty()) {
                log.info("指定 DNS 解析成功, dnsServer: {}, domain: {}, ips: {}", dnsServer, domain, ips);
                return ips.toArray(new String[0]);
            }
            log.warn("指定 DNS 未解析到记录, dnsServer: {}, domain: {}", dnsServer, domain);
        } catch (Exception e) {
            log.warn("指定 DNS 解析失败, dnsServer: {}, domain: {}, error: {}",
                    dnsServer, domain, e.getMessage());
        }
        return null;
    }

    /**
     * 获取当前运行环境读取到的系统 DNS 列表。
     *
     * @return  系统 DNS 列表
     */
    public static List<String> getSystemDnsServers() {
        ResolverConfig resolverConfig = ResolverConfig.getCurrentConfig();
        if (resolverConfig == null || resolverConfig.servers() == null) {
            return Collections.emptyList();
        }

        List<String> result = new ArrayList<>();
        for (InetSocketAddress inetSocketAddress : resolverConfig.servers()) {
            if (inetSocketAddress == null || StrUtil.isBlank(inetSocketAddress.getHostString())) {
                continue;
            }
            if (inetSocketAddress.getPort() > 0 && inetSocketAddress.getPort() != DEFAULT_DNS_PORT) {
                result.add(inetSocketAddress.getHostString() + ":" + inetSocketAddress.getPort());
            } else {
                result.add(inetSocketAddress.getHostString());
            }
        }
        return result;
    }

    /**
     * 解析 DNS 服务器配置。
     *
     * @param   dnsServer
     *          DNS 服务器字符串
     *
     * @return  解析结果
     */
    public static DnsServerConfig parseDnsServerConfig(String dnsServer) {
        String trimmed = StrUtil.trim(dnsServer);
        if (StrUtil.isBlank(trimmed)) {
            throw new IllegalArgumentException("DNS 服务器格式错误: " + dnsServer);
        }
        if (trimmed.startsWith("[")) {
            int bracketIndex = trimmed.indexOf(']');
            if (bracketIndex < 0) {
                throw new IllegalArgumentException("DNS 服务器格式错误: " + dnsServer);
            }
            String host = trimmed.substring(1, bracketIndex);
            validateHost(host, dnsServer);
            if (bracketIndex == trimmed.length() - 1) {
                return new DnsServerConfig(host, DEFAULT_DNS_PORT);
            }
            if (trimmed.charAt(bracketIndex + 1) != ':') {
                throw new IllegalArgumentException("DNS 服务器格式错误: " + dnsServer);
            }
            return new DnsServerConfig(host, parsePort(trimmed.substring(bracketIndex + 2), dnsServer));
        }

        int firstColonIndex = trimmed.indexOf(':');
        int lastColonIndex = trimmed.lastIndexOf(':');
        if (firstColonIndex >= 0 && firstColonIndex == lastColonIndex) {
            String host = trimmed.substring(0, firstColonIndex);
            validateHost(host, dnsServer);
            return new DnsServerConfig(host, parsePort(trimmed.substring(firstColonIndex + 1), dnsServer));
        }
        validateHost(trimmed, dnsServer);
        return new DnsServerConfig(trimmed, DEFAULT_DNS_PORT);
    }

    /**
     * 归一化查询域名，避免受本地 search domain 影响。
     *
     * @param   domain
     *          原始域名
     *
     * @return  归一化后的域名
     */
    private static String normalizeLookupDomain(String domain) {
        return domain.endsWith(".") ? domain : domain + ".";
    }

    /**
     * 查询指定记录类型。
     *
     * @param   domain
     *          域名
     *
     * @param   type
     *          记录类型, 见 {@link Type}，例如 Type.A 或 Type.AAAA
     *
     * @param   resolver
     *          指定 DNS 解析器
     *
     * @return  解析出的 IP 列表
     */
    private static List<String> queryRecords(String domain, int type, SimpleResolver resolver) throws TextParseException {
        Lookup lookup = new Lookup(domain, type);
        lookup.setResolver(resolver);
        lookup.setCache(null);
        Record[] records = lookup.run();
        List<String> result = new ArrayList<>();
        if (records == null) {
            return result;
        }
        for (Record record : records) {
            if (record instanceof ARecord aRecord) {
                result.add(aRecord.getAddress().getHostAddress());
                continue;
            }
            if (record instanceof AAAARecord aaaaRecord) {
                result.add(aaaaRecord.getAddress().getHostAddress());
            }
        }
        return result;
    }

    /**
     * 校验主机格式。
     *
     * @param   host
     *          主机
     * @param   originalDnsServer
     *          原始 DNS 配置
     */
    private static void validateHost(String host, String originalDnsServer) {
        if (StrUtil.isBlank(host) || StrUtil.containsBlank(host)) {
            throw new IllegalArgumentException("DNS 服务器格式错误: " + originalDnsServer);
        }
    }

    /**
     * 解析端口并校验范围。
     *
     * @param   portText
     *          端口文本
     * @param   originalDnsServer
     *          原始 DNS 配置
     *
     * @return  端口
     */
    private static int parsePort(String portText, String originalDnsServer) {
        try {
            int port = Integer.parseInt(portText);
            if (port <= 0 || port > 65535) {
                throw new IllegalArgumentException("DNS 服务器格式错误: " + originalDnsServer);
            }
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("DNS 服务器格式错误: " + originalDnsServer, e);
        }
    }

    public record DnsServerConfig(String host, int port) {
    }

}