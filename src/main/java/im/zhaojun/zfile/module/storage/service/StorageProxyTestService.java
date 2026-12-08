package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.module.storage.model.result.ProxyTestResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Duration;

/**
 * 网络代理连通性测试。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class StorageProxyTestService {

    /** 默认连接超时(秒) */
    static final int DEFAULT_CONNECT_TIMEOUT_SECONDS = 5;

    /** 默认读取超时(秒) */
    static final int DEFAULT_READ_TIMEOUT_SECONDS = 10;

    /** 测试允许的最大超时(秒), 避免界面长时间卡死 */
    static final int MAX_TIMEOUT_SECONDS = 15;

    /**
     * 使用指定代理配置测试到目标地址的连通性。目标地址与超时由 {@link NetworkProxyService#check} 补齐并校验。
     *
     * @param   proxyConfig
     *          代理配置
     * @param   targetUrl
     *          目标测试地址
     * @param   connectTimeoutSecond
     *          连接超时(秒)
     * @param   readTimeoutSecond
     *          读取超时(秒)
     *
     * @return  测试结果, 拿到任意 HTTP 响应即视为代理连通
     */
    public ProxyTestResult testProxy(ProxyConfig proxyConfig, String targetUrl, int connectTimeoutSecond,
                                     int readTimeoutSecond) {
        URI uri;
        try {
            uri = URI.create(targetUrl);
        } catch (IllegalArgumentException e) {
            return ProxyTestResult.fail("目标地址格式错误", 0, targetUrl);
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            return ProxyTestResult.fail("目标地址需为完整 URL(含 http:// 或 https://)", 0, targetUrl);
        }

        RestClientHandle handle = RestClientSupport.createHandle(builder -> builder
                .proxyConfig(proxyConfig)
                .connectTimeout(Duration.ofSeconds(connectTimeoutSecond))
                .readTimeout(Duration.ofSeconds(readTimeoutSecond))
                .followRedirects(false));

        long start = System.currentTimeMillis();
        try {
            ResponseEntity<Void> response = handle.getRestClient()
                    .get()
                    .uri(uri)
                    .retrieve()
                    .toBodilessEntity();
            return ProxyTestResult.ok(response.getStatusCode().value(), System.currentTimeMillis() - start, targetUrl);
        } catch (RestClientResponseException e) {
            // 拿到了 HTTP 响应(4xx/5xx), 说明流量已经过代理到达目标 -> 代理连通
            return ProxyTestResult.ok(e.getStatusCode().value(), System.currentTimeMillis() - start, targetUrl);
        } catch (ResourceAccessException e) {
            // IO / 连接级异常 -> 代理不通
            long cost = System.currentTimeMillis() - start;
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("代理连通性测试失败: target={}, proxy={}, reason={}",
                    uri.getHost(), proxyConfig.friendlyAddress(), reason);
            return ProxyTestResult.fail("无法连接: " + reason, cost, targetUrl);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("代理连通性测试异常: target={}, proxy={}, reason={}",
                    uri.getHost(), proxyConfig.friendlyAddress(), reason);
            return ProxyTestResult.fail("测试异常: " + reason, cost, targetUrl);
        }
    }

}