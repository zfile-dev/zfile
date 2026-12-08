package im.zhaojun.zfile.core.net.rest.connector;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.support.HttpLogLevelResolver;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.core.net.rest.logging.HttpWireLogContext;
import im.zhaojun.zfile.core.net.rest.support.SslUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.impl.routing.DefaultProxyRoutePlanner;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.DefaultHostnameVerifier;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.io.SocketConfig;
import org.apache.hc.core5.ssl.SSLContexts;
import org.apache.hc.core5.util.Timeout;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import java.net.InetSocketAddress;
import java.time.Duration;

/**
 * Apache HttpClient5 请求工厂构建器。
 *
 * <p>基于 Apache HttpClient5 构建 Spring 的 {@link ClientHttpRequestFactory}，
 * 支持连接池、超时配置、SSL 跳过、代理设置等功能。</p>
 */
@Slf4j
public class ApacheClientHttpRequestFactoryBuilder {

    /**
     * 根据配置构建 HTTP 请求工厂。
     *
     * @param profile 客户端配置
     * @return HTTP 请求工厂实例
     */
    public ClientHttpRequestFactory build(RestClientProfile profile) {
        boolean skipSsl = profile.isSkipSslVerification();
        SSLContext sslContext = skipSsl ? SslUtils.createUnsafeSslContext() : SSLContexts.createDefault();
        HostnameVerifier verifier = skipSsl ? NoopHostnameVerifier.INSTANCE : new DefaultHostnameVerifier();

        TlsSocketStrategy tlsStrategy = buildTlsStrategy(sslContext, verifier);
        PoolingHttpClientConnectionManagerBuilder cmBuilder =
                PoolingHttpClientConnectionManagerBuilder.create()
                        .setMaxConnTotal(profile.getMaxConnTotal())
                        .setMaxConnPerRoute(profile.getMaxConnPerRoute())
                        .setTlsSocketStrategy(tlsStrategy)
                        .setDefaultConnectionConfig(buildConnectionConfig(profile))
                        .setDefaultSocketConfig(buildSocketConfig(profile));
        DnsResolver dnsResolver = profile.getDnsResolver();
        if (dnsResolver != null) {
            cmBuilder.setDnsResolver(dnsResolver);
        }
        PoolingHttpClientConnectionManager connectionManager = cmBuilder.build();

        RequestConfig requestConfig = RequestConfig.custom()
                .setResponseTimeout(Timeout.ofMilliseconds(readTimeout(profile)))
                .build();

        HttpClientBuilder clientBuilder = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling();
        configureUserAgentForwarding(clientBuilder);
        configureProxy(clientBuilder, profile.getProxyConfig());
        configureWireLog(clientBuilder, profile);

        CloseableHttpClient httpClient = clientBuilder.build();
        return new HttpComponentsClientHttpRequestFactory(httpClient);
    }

    /**
     * 当前线程存在 Servlet 请求时，将其 User-Agent 透传给出站请求。
     *
     * <p>出站请求已显式指定 User-Agent 时不覆盖；没有请求上下文或入站 User-Agent 为空时不设置，
     * 由 Apache HttpClient 继续生成默认 User-Agent。</p>
     */
    private void configureUserAgentForwarding(HttpClientBuilder builder) {
        builder.addRequestInterceptorFirst((request, _, _) -> {
            if (request.containsHeader(HttpHeaders.USER_AGENT)) {
                return;
            }
            if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
                return;
            }
            String userAgent = attributes.getRequest().getHeader(HttpHeaders.USER_AGENT);
            if (userAgent != null && !userAgent.isBlank()) {
                request.setHeader(HttpHeaders.USER_AGENT, userAgent);
            }
        });
    }

    /**
     * 获取连接超时时间（毫秒）。
     */
    private long connectTimeout(RestClientProfile profile) {
        Duration duration = profile.getConnectTimeout();
        return (duration != null ? duration : RestClientProfile.DEFAULT_CONNECT_TIMEOUT).toMillis();
    }

    /**
     * 获取读取超时时间（毫秒）。
     */
    private long readTimeout(RestClientProfile profile) {
        Duration duration = profile.getReadTimeout();
        return (duration != null ? duration : RestClientProfile.DEFAULT_READ_TIMEOUT).toMillis();
    }

    /**
     * 构建 TLS 套接字策略。
     */
    private TlsSocketStrategy buildTlsStrategy(SSLContext sslContext, HostnameVerifier verifier) {
        return ClientTlsStrategyBuilder.create()
                .setSslContext(sslContext)
                .setHostnameVerifier(verifier)
                .buildClassic();
    }

    /**
     * 配置代理。
     *
     * <p>HTTP 代理：通过 RoutePlanner 配置，并支持用户名密码认证。</p>
     * <p>SOCKS 代理：通过 {@link SocketConfig} 配置（见 {@link #buildSocketConfig(RestClientProfile)}）。</p>
     */
    private void configureProxy(HttpClientBuilder builder, ProxyConfig proxyConfig) {
        if (proxyConfig == null || !proxyConfig.isEnabled()) {
            return;
        }
        if (proxyConfig.getType() == ProxyType.HTTP) {
            HttpHost proxyHost = new HttpHost(proxyConfig.getHost(), proxyConfig.getPort());
            builder.setRoutePlanner(new DefaultProxyRoutePlanner(proxyHost));
            if (proxyConfig.hasCredential()) {
                BasicCredentialsProvider provider = new BasicCredentialsProvider();
                provider.setCredentials(new AuthScope(proxyHost),
                        new UsernamePasswordCredentials(proxyConfig.getUsername(), proxyConfig.getPassword().toCharArray()));
                builder.setDefaultCredentialsProvider(provider);
            }
        }
    }

    /**
     * 在 Apache HttpClient5 层采集实际请求头，便于在上层日志中输出与底层一致的请求头信息。
     *
     * 仅在日志级别为 HEADERS 或 BODY 时生效。
     */
    private void configureWireLog(HttpClientBuilder builder, RestClientProfile profile) {
        HttpLogLevel level = HttpLogLevelResolver.resolve(profile);
        if (level == HttpLogLevel.NONE || level == HttpLogLevel.BASIC) {
            return;
        }
        builder.addRequestInterceptorLast((request, _, _) -> {
            Header[] headers = request.getHeaders();

            // 将底层实际请求头写入 Wire 上下文，供 RestClientLoggingInterceptor 使用
            HttpHeaders wireHeaders = new HttpHeaders();
            if (headers != null) {
                for (Header header : headers) {
                    if (header == null || header.getName() == null) {
                        continue;
                    }
                    String name = header.getName();
                    String value = header.getValue();
                    wireHeaders.add(name, value == null ? "" : value);
                }
            }
            HttpWireLogContext.set(wireHeaders);
        });
    }

    /**
     * 构建连接配置，包含连接超时。
     */
    private ConnectionConfig buildConnectionConfig(RestClientProfile profile) {
        return ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connectTimeout(profile)))
                .build();
    }

    /**
     * 构建 Socket 配置，包含读取超时和 SOCKS 代理设置。
     */
    private SocketConfig buildSocketConfig(RestClientProfile profile) {
        SocketConfig.Builder builder = SocketConfig.custom()
                .setSoTimeout(Timeout.ofMilliseconds(readTimeout(profile)));
        ProxyConfig proxyConfig = profile.getProxyConfig();
        if (proxyConfig != null && proxyConfig.isEnabled() && proxyConfig.getType() == ProxyType.SOCKS) {
            builder.setSocksProxyAddress(new InetSocketAddress(proxyConfig.getHost(), proxyConfig.getPort()));
        }
        return builder.build();
    }

}