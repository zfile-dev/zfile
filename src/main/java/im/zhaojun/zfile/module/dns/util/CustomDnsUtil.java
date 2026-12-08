package im.zhaojun.zfile.module.dns.util;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.DnsLookupUtil;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.DnsResolver;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * 按 DNS 模式发送请求：自定义模式且配置了 DNS 服务器时先用该服务器解析，请求失败后回退系统 DNS。
 */
@Slf4j
public class CustomDnsUtil {

    private CustomDnsUtil() {
    }

    /**
     * 创建使用指定 DNS 服务器的解析器。
     *
     * @param   dnsServer
     *          DNS 服务器，例如 `223.5.5.5` 或 `223.5.5.5:53`
     *
     * @return  DnsResolver 实例
     */
    private static DnsResolver createDnsResolver(String dnsServer) {
        return new DnsServerResolver(dnsServer);
    }

    /**
     * 按当前 DNS 模式发送 GET 请求。
     *
     * <p>自定义 DNS 模式下优先使用自定义 DNS，请求失败后再回退系统 DNS。</p>
     *
     * @param   domain
     *          目标域名
     *
     * @param   path
     *          请求路径
     *
     * @param   restClientHandle
     *          系统 DNS 句柄
     *
     * @param   dnsMode
     *          当前 DNS 模式
     *
     * @param   dnsServer
     *          自定义 DNS 地址
     *
     * @return  响应内容
     */
    public static @Nullable String requestWithConfiguredDns(String domain, String path, RestClientHandle restClientHandle,
                                                            DnsModeEnum dnsMode, String dnsServer) {
        return executeWithConfiguredDns("GET", domain, dnsMode, dnsServer, restClientHandle,
                handle -> handle.getRestClient()
                        .get()
                        .uri("https://" + domain + path)
                        .retrieve()
                        .body(String.class));
    }

    /**
     * 按当前 DNS 模式发送 POST JSON 请求。
     *
     * <p>自定义 DNS 模式下优先使用自定义 DNS，请求失败后再回退系统 DNS。</p>
     *
     * @param   domain
     *          目标域名
     *
     * @param   path
     *          请求路径
     *
     * @param   jsonBody
     *          JSON 请求体
     *
     * @param   restClientHandle
     *          系统 DNS 句柄
     *
     * @param   dnsMode
     *          当前 DNS 模式
     *
     * @param   dnsServer
     *          自定义 DNS 地址
     *
     * @return  响应内容
     */
    public static @Nullable String requestPostJsonWithConfiguredDns(String domain, String path, String jsonBody,
                                                                    RestClientHandle restClientHandle,
                                                                    DnsModeEnum dnsMode, String dnsServer) {
        return executeWithConfiguredDns("POST JSON", domain, dnsMode, dnsServer, restClientHandle,
                handle -> handle.getRestClient()
                        .post()
                        .uri("https://" + domain + path)
                        .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
                        .body(jsonBody)
                        .retrieve()
                        .body(String.class));
    }

    /**
     * 按当前 DNS 模式执行请求。
     *
     * @param   requestType
     *          请求类型
     *
     * @param   domain
     *          目标域名
     *
     * @param   dnsMode
     *          当前 DNS 模式
     *
     * @param   dnsServer
     *          自定义 DNS
     *
     * @param   restClientHandle
     *          系统 DNS 句柄
     *
     * @param   requestExecutor
     *          请求执行器
     *
     * @return  响应内容，失败返回 null
     */
    private static @Nullable String executeWithConfiguredDns(String requestType, String domain,
                                                             @Nullable DnsModeEnum dnsMode,
                                                             @Nullable String dnsServer,
                                                             RestClientHandle restClientHandle,
                                                             RequestExecutor requestExecutor) {
        if (dnsMode == DnsModeEnum.CUSTOM && StrUtil.isNotBlank(dnsServer)) {
            RestClientHandle customDnsHandle = createDnsServerHandle(restClientHandle, dnsServer);
            log.info("使用自定义 DNS 优先请求, type: {}, domain: {}, dnsServer: {}", requestType, domain, dnsServer);
            try {
                String result = requestExecutor.execute(customDnsHandle);
                log.info("自定义 DNS 请求成功, type: {}, domain: {}, dnsServer: {}", requestType, domain, dnsServer);
                return result;
            } catch (Exception e) {
                log.warn("自定义 DNS 请求失败，回退系统 DNS. type: {}, domain: {}, dnsServer: {}, error: {}",
                        requestType, domain, dnsServer, e.getMessage());
            }
        }

        try {
            String result = requestExecutor.execute(restClientHandle);
            if (dnsMode == DnsModeEnum.CUSTOM && StrUtil.isNotBlank(dnsServer)) {
                log.info("系统 DNS 回退请求成功, type: {}, domain: {}", requestType, domain);
            }
            return result;
        } catch (Exception e) {
            log.warn("系统 DNS 请求失败, type: {}, domain: {}, error: {}", requestType, domain, e.getMessage());
            return null;
        }
    }

    /**
     * 基于指定 DNS 服务器创建专用 RestClient 句柄。
     *
     * @param   restClientHandle
     *          原始 RestClient 句柄
     *
     * @param   dnsServer
     *          DNS 服务器
     *
     * @return  指定 DNS 的 RestClient 句柄
     */
    private static RestClientHandle createDnsServerHandle(RestClientHandle restClientHandle, String dnsServer) {
        return RestClientSupport.createHandle(restClientHandle.getProfile().toBuilder()
                .dnsResolver(createDnsResolver(dnsServer))
                .build());
    }

    /**
     * IP 列表转为 HttpClient 可识别的地址数组。
     *
     * @param   host
     *          域名
     *
     * @param   ips
     *          IP 列表
     *
     * @param   dnsServer
     *          DNS 服务器
     *
     * @return  地址数组
     *
     * @throws  UnknownHostException
     *          当所有 IP 都无效时抛出
     */
    private static InetAddress[] toInetAddresses(String host, String[] ips, String dnsServer) throws UnknownHostException {
        List<InetAddress> addressList = new ArrayList<>(ips.length);
        for (String ip : ips) {
            try {
                addressList.add(InetAddress.getByAddress(host, InetAddress.getByName(ip).getAddress()));
            } catch (UnknownHostException e) {
                log.warn("指定 DNS 返回了非法 IP，已忽略. host: {}, dnsServer: {}, ip: {}, error: {}",
                        host, dnsServer, ip, e.getMessage());
            }
        }
        if (addressList.isEmpty()) {
            throw new UnknownHostException("指定 DNS 返回的 IP 全部无效: " + host + ", dnsServer=" + dnsServer);
        }
        return addressList.toArray(new InetAddress[0]);
    }

    /**
     * 基于指定 DNS 的 HttpClient 解析器。
     */
    private record DnsServerResolver(String dnsServer) implements DnsResolver {

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            String[] ips = DnsLookupUtil.resolveByDnsServer(host, dnsServer);
            if (ips == null || ips.length == 0) {
                throw new UnknownHostException("指定 DNS 未解析到结果: " + host + ", dnsServer=" + dnsServer);
            }
            return toInetAddresses(host, ips, dnsServer);
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host;
        }
    }

    @FunctionalInterface
    private interface RequestExecutor {

        String execute(RestClientHandle restClientHandle);

    }

}