package im.zhaojun.zfile.module.storage.support;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.http.apache.ProxyConfiguration;

import java.net.URI;

/**
 * S3 HTTP 客户端构建工具，支持 http Proxy。
 *
 * @author zhaojun
 */
@Slf4j
public final class S3ProxyHttpClients {

    private S3ProxyHttpClients() {
    }

    public static SdkHttpClient.Builder<?> builder(ProxyConfig cfg) {
        ProxyConfiguration.Builder proxyBuilder = ProxyConfiguration.builder()
                .useSystemPropertyValues(false)
                .useEnvironmentVariableValues(false);
        if (cfg.isEnabled() && cfg.getType() == ProxyType.HTTP) {
            proxyBuilder.endpoint(URI.create("http://" + cfg.getHost() + ":" + cfg.getPort()));
            if (cfg.hasCredential()) {
                proxyBuilder.username(cfg.getUsername()).password(cfg.getPassword());
            }
            log.info("S3 系请求使用网络出站代理(HTTP) {}", cfg.friendlyAddress());
        } else if (cfg.isEnabled() && cfg.getType() == ProxyType.SOCKS) {
            log.warn("配置了 SOCKS 代理, 但 S3 系暂不支持 SOCKS 出站代理, 已忽略并直连");
        }
        return ApacheHttpClient.builder().proxyConfiguration(proxyBuilder.build());
    }

}