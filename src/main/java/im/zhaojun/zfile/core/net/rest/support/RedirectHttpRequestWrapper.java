package im.zhaojun.zfile.core.net.rest.support;

import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.support.HttpRequestWrapper;

/**
 * 用于跳转的 HttpRequest 包装器。
 */
public class RedirectHttpRequestWrapper extends HttpRequestWrapper {

    private final HttpMethod method;

    private final URI uri;

    private final HttpHeaders headers;

    public RedirectHttpRequestWrapper(HttpRequest request, HttpMethod method, URI uri, boolean resetBodyHeaders) {
        super(request);
        this.method = method;
        this.uri = uri;
        HttpHeaders source = request.getHeaders();
        HttpHeaders copy = new HttpHeaders();
        if (!source.isEmpty()) {
            copy.putAll(source);
        }
        this.headers = copy;
        if (resetBodyHeaders) {
            this.headers.remove(HttpHeaders.CONTENT_LENGTH);
            this.headers.remove(HttpHeaders.CONTENT_TYPE);
        }
        // 跨域重定向时更新 Host 头
        String newHost = uri.getHost();
        if (newHost != null) {
            int port = uri.getPort();
            this.headers.set(HttpHeaders.HOST, port > 0 && port != 80 && port != 443 ? newHost + ":" + port : newHost);
        }
    }

    @Override
    public HttpMethod getMethod() {
        return method;
    }

    @Override
    public URI getURI() {
        return uri;
    }

    @Override
    public HttpHeaders getHeaders() {
        return headers;
    }

}