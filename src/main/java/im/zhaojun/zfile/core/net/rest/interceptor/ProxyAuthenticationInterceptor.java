package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.support.ProxyAuthenticatorSupport;
import java.io.IOException;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.HttpRequest;

/**
 * 代理认证拦截器，确保代理凭证上下文只在当前请求期间生效。
 */
public class ProxyAuthenticationInterceptor implements ClientHttpRequestInterceptor {

    private final ProxyConfig proxyConfig;

    public ProxyAuthenticationInterceptor(RestClientProfile profile) {
        this.proxyConfig = profile.getProxyConfig();
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        return ProxyAuthenticatorSupport.callWith(proxyConfig,
                () -> execution.execute(request, body));
    }

}