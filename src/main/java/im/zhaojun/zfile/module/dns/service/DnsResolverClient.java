package im.zhaojun.zfile.module.dns.service;

import java.net.InetAddress;
import java.util.List;

/**
 * DNS 解析客户端。
 *
 * @author zhaojun
 */
public interface DnsResolverClient {

    /**
     * 读取系统 DNS 服务器列表。
     *
     * @return  系统 DNS 服务器列表
     */
    List<String> getSystemDnsServers();

    /**
     * 使用系统 DNS 解析域名。
     *
     * @param   domain
     *          域名
     * @return  解析结果
     */
    InetAddress[] resolveBySystemDns(String domain) throws Exception;

    /**
     * 使用指定 DNS 服务器解析域名。
     *
     * @param   domain
     *          域名
     * @param   dnsServer
     *          DNS 服务器配置
     * @return  解析出的 IP 列表
     */
    String[] resolveByCustomDns(String domain, String dnsServer);

}