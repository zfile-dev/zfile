package im.zhaojun.zfile.core.net.rest.manager;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.connector.ApacheClientHttpRequestFactoryBuilder;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.core.net.rest.interceptor.ProxyAuthenticationInterceptor;
import im.zhaojun.zfile.core.net.rest.interceptor.RestClientLoggingInterceptor;
import im.zhaojun.zfile.core.net.rest.interceptor.RestClientRateLimitInterceptor;
import im.zhaojun.zfile.core.net.rest.interceptor.RestClientRedirectInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

import java.util.function.Consumer;

/**
 * RestClient 统一管理入口。
 *
 * <p>负责创建和配置 RestClient 实例，自动添加代理认证、重定向处理、日志记录等拦截器。</p>
 */
@Slf4j
public class RestClientManager {

    private final ApacheClientHttpRequestFactoryBuilder apacheBuilder = new ApacheClientHttpRequestFactoryBuilder();

    /**
     * 通过自定义配置创建 RestClient。
     *
     * @param customizer 配置自定义器
     * @return RestClient 句柄
     */
    public RestClientHandle create(Consumer<RestClientProfile.RestClientProfileBuilder> customizer) {
        return create(customizer, (ClientHttpRequestInterceptor[]) null);
    }

    /**
     * 通过自定义配置和额外拦截器创建 RestClient。
     *
     * @param customizer   配置自定义器
     * @param interceptors 额外的请求拦截器
     * @return RestClient 句柄
     */
    public RestClientHandle create(Consumer<RestClientProfile.RestClientProfileBuilder> customizer,
                                   ClientHttpRequestInterceptor... interceptors) {
        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        customizer.accept(builder);
        RestClientProfile profile = builder.build();
        return create(profile, interceptors);
    }

    /**
     * 通过配置对象创建 RestClient。
     *
     * @param profile 客户端配置
     * @return RestClient 句柄
     */
    public RestClientHandle create(RestClientProfile profile) {
        return create(profile, (ClientHttpRequestInterceptor[]) null);
    }

    /**
     * 根据配置和额外拦截器创建 RestClient。
     *
     * @param profile      客户端配置
     * @param interceptors 额外的请求拦截器
     * @return RestClient 句柄
     */
    public RestClientHandle create(RestClientProfile profile, ClientHttpRequestInterceptor... interceptors) {
        RestClient restClient = buildRestClient(profile, interceptors);
        // 创建流式 RestClient 的工厂，用于懒加载
        return new RestClientHandle(restClient, profile,
                streamingProfile -> buildRestClient(streamingProfile, interceptors));
    }

    /**
     * 根据配置和拦截器构建 RestClient 实例。
     */
    private RestClient buildRestClient(RestClientProfile profile, ClientHttpRequestInterceptor... interceptors) {
        if (log.isDebugEnabled()) {
            log.debug("构建 RestClient: storage={}, proxy={}, skipSsl={}, redirect={}, customDns={}",
                    profile.storageLabel(),
                    profile.getProxyConfig() != null && profile.getProxyConfig().isEnabled()
                            ? profile.getProxyConfig().friendlyAddress() : "disabled",
                    profile.isSkipSslVerification(),
                    profile.isFollowRedirects() ? "follow(" + profile.getMaxRedirects() + ")" : "disabled",
                    profile.getDnsResolver() == null ? "disabled" : "enabled");
        }

        ClientHttpRequestFactory factory = apacheBuilder.build(profile);
        ClientHttpRequestFactory requestFactory = profile.isDisableBuffering()
                ? factory : new BufferingClientHttpRequestFactory(factory);
        RestClient.Builder builder = RestClient.builder().requestFactory(requestFactory);
        // 限流拦截器放在最前面，确保在发起请求前进行限流
        if (profile.getRateLimitQps() > 0) {
            if (log.isDebugEnabled()) {
                log.debug("启用限流拦截器: qps={}", profile.getRateLimitQps());
            }
            builder.requestInterceptor(new RestClientRateLimitInterceptor(profile));
        }
        ProxyConfig proxyConfig = profile.getProxyConfig();
        if (proxyConfig != null && proxyConfig.isEnabled()
                && proxyConfig.getType() == ProxyType.SOCKS && proxyConfig.hasCredential()) {
            if (log.isDebugEnabled()) {
                log.debug("启用 SOCKS 代理认证拦截器");
            }
            builder.requestInterceptor(new ProxyAuthenticationInterceptor(profile));
        }
        if (interceptors != null) {
            for (ClientHttpRequestInterceptor interceptor : interceptors) {
                if (interceptor != null) {
                    builder.requestInterceptor(interceptor);
                }
            }
        }
        // 日志拦截器包裹重定向拦截器，确保记录最终响应（重定向后的结果）
        builder.requestInterceptor(new RestClientLoggingInterceptor(profile));
        builder.requestInterceptor(new RestClientRedirectInterceptor(profile));
        return builder.build();
    }

}