package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.exception.RestClientRedirectException;
import im.zhaojun.zfile.core.net.rest.support.RedirectHttpRequestWrapper;
import im.zhaojun.zfile.core.net.ssrf.OutboundUrlGuard;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.HttpRequest;

/**
 * 按配置跟随 HTTP 重定向并限制跳转次数，根据状态码调整请求方法和请求体。
 * 跨主机跳转时更新 Host 头。
 */
public class RestClientRedirectInterceptor implements ClientHttpRequestInterceptor {

    private final RestClientProfile profile;

    public RestClientRedirectInterceptor(RestClientProfile profile) {
        this.profile = profile;
    }

    /**
     * 拦截请求并处理重定向。
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        OutboundUrlGuard guard = profile.getOutboundUrlGuard();
        if (guard != null) {
            guard.assertUriAllowed(request.getURI());
        }
        if (!profile.isFollowRedirects()) {
            return execution.execute(request, body);
        }
        HttpRequest currentRequest = request;
        byte[] currentBody = body;
        int redirectCount = 0;
        while (true) {
            ClientHttpResponse response = execution.execute(currentRequest, currentBody);
            boolean redirect = isRedirect(response);
            try {
                if (!redirect) {
                    return response;
                }
                if (redirectCount >= profile.getMaxRedirects()) {
                    throw new RestClientRedirectException("超过最大跳转次数: " + profile.getMaxRedirects());
                }
                URI location = resolveLocation(currentRequest.getURI(), response.getHeaders());
                // 逐跳校验重定向目标，防止经 302 等跳转绕过初始地址校验访问内网
                if (guard != null) {
                    guard.assertUriAllowed(location);
                }
                HttpMethod newMethod = determineMethod(currentRequest.getMethod(), response.getStatusCode());
                boolean dropBody = shouldDropBody(newMethod);
                currentRequest = new RedirectHttpRequestWrapper(currentRequest, newMethod, location, dropBody);
                currentBody = dropBody ? new byte[0] : body;
                redirectCount++;
            } finally {
                if (redirect) {
                    response.close();
                }
            }
        }
    }

    /**
     * 判断响应是否为重定向状态码。
     */
    private boolean isRedirect(ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    /**
     * 解析重定向目标 URI，支持相对路径和绝对路径。
     */
    private URI resolveLocation(URI requestUri, HttpHeaders headers) {
        URI location = headers.getLocation();
        if (location == null) {
            return requestUri;
        }
        if (location.isAbsolute()) {
            return location;
        }
        return requestUri.resolve(location);
    }

    /**
     * 根据状态码确定重定向后的请求方法。
     *
     * <p>303 状态码强制转为 GET；301/302 状态码下 POST 请求转为 GET。</p>
     */
    private HttpMethod determineMethod(HttpMethod original, HttpStatusCode statusCode) {
        int status = statusCode.value();
        if (status == 303) {
            return HttpMethod.GET;
        }
        if ((status == 301 || status == 302) && HttpMethod.POST.equals(original)) {
            return HttpMethod.GET;
        }
        return original;
    }

    /**
     * 判断重定向时是否应丢弃请求体。
     */
    private boolean shouldDropBody(HttpMethod newMethod) {
        return newMethod == HttpMethod.GET || newMethod == HttpMethod.HEAD;
    }

}