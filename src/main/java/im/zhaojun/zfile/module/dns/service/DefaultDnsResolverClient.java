package im.zhaojun.zfile.module.dns.service;

import im.zhaojun.zfile.core.util.DnsLookupUtil;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.util.List;

/**
 * 默认 DNS 解析客户端。
 *
 * @author zhaojun
 */
@Service
public class DefaultDnsResolverClient implements DnsResolverClient {

    @Override
    public List<String> getSystemDnsServers() {
        return DnsLookupUtil.getSystemDnsServers();
    }

    @Override
    public InetAddress[] resolveBySystemDns(String domain) throws Exception {
        return InetAddress.getAllByName(domain);
    }

    @Override
    public String[] resolveByCustomDns(String domain, String dnsServer) {
        return DnsLookupUtil.resolveByDnsServer(domain, dnsServer);
    }

}