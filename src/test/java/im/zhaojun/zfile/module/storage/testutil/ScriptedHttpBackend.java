package im.zhaojun.zfile.module.storage.testutil;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 脚本化的出站 HTTP 后端：按注册顺序匹配请求并记录实际发出的请求，不访问网络。
 *
 * <p>通过 {@link #restClientManager()} 注入被测存储源，业务拦截器仍会执行。</p>
 */
public class ScriptedHttpBackend implements ClientHttpRequestFactory {

    /**
     * 实际发出的请求快照。
     */
    public record Recorded(HttpMethod method, URI uri, HttpHeaders headers, String body) {

        /**
         * 返回 scheme、host、path 拼接结果，不含 query。
         */
        public String endpoint() {
            return uri.getScheme() + "://" + uri.getHost() + uri.getPath();
        }

        /**
         * 返回指定 query 参数解码后的值。
         */
        public String query(String name) {
            for (String pair : uri.getRawQuery() == null ? new String[0] : uri.getRawQuery().split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && pair.substring(0, eq).equals(name)) {
                    return java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                }
            }
            return null;
        }

        /**
         * 返回 form 表单请求体中指定字段解码后的值。
         */
        public String form(String name) {
            if (headers.getContentType() != null && MediaType.MULTIPART_FORM_DATA.includes(headers.getContentType())) {
                String boundary = headers.getContentType().getParameter("boundary");
                for (String part : body.split(Pattern.quote("--" + boundary))) {
                    int split = part.indexOf("\r\n\r\n");
                    if (split >= 0 && part.substring(0, split).contains("name=\"" + name + "\"")) {
                        return part.substring(split + 4, part.length() - 2);
                    }
                }
                return null;
            }
            for (String pair : body.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && pair.substring(0, eq).equals(name)) {
                    return java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                }
            }
            return null;
        }

    }

    /**
     * 模拟响应。
     */
    public record Reply(int status, String body, Map<String, String> headers) {

        private static final Pattern RANGE = Pattern.compile("bytes=(\\d+)-(\\d+)");

        public Reply(int status, String body) {
            this(status, body, Map.of());
        }

        public static Reply ok(String body) {
            return new Reply(200, body);
        }

        /**
         * 按请求的 Range 头以 206 返回 content 的对应区间；起始位置越界时返回 416，未带 Range 时以 200 返回完整内容。
         */
        public static Reply range(Recorded request, String content) {
            Matcher matcher = RANGE.matcher(String.valueOf(request.headers().getFirst(HttpHeaders.RANGE)));
            if (!matcher.matches()) {
                return ok(content);
            }
            int start = Integer.parseInt(matcher.group(1));
            if (start >= content.length()) {
                return new Reply(416, "", Map.of(HttpHeaders.CONTENT_RANGE, "bytes */" + content.length()));
            }
            int end = Math.min(Integer.parseInt(matcher.group(2)), content.length() - 1);
            return new Reply(206, content.substring(start, end + 1),
                    Map.of(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + content.length()));
        }

    }

    private record Route(String method, String endpoint, Function<Recorded, Reply> handler) {

    }

    private final List<Route> routes = new ArrayList<>();

    private final List<Recorded> requests = new CopyOnWriteArrayList<>();

    private final List<RestClientProfile> profiles = new CopyOnWriteArrayList<>();

    /**
     * 注册固定响应路由，endpoint 为 {@code scheme://host/path}，不含 query。
     */
    public ScriptedHttpBackend on(String method, String endpoint, String jsonBody) {
        return on(method, endpoint, request -> Reply.ok(jsonBody));
    }

    /**
     * 注册按请求动态生成响应的路由，多个路由匹配同一请求时先注册者优先。
     */
    public ScriptedHttpBackend on(String method, String endpoint, Function<Recorded, Reply> handler) {
        routes.add(new Route(method, endpoint, handler));
        return this;
    }

    /**
     * 返回已记录的全部请求副本。
     */
    public List<Recorded> requests() {
        return List.copyOf(requests);
    }

    /**
     * 返回被测代码创建出站句柄时应用自定义器后得到的配置，按创建顺序排列。
     */
    public List<RestClientProfile> profiles() {
        return List.copyOf(profiles);
    }

    /**
     * 返回访问过指定 endpoint 的请求。
     */
    public List<Recorded> requestsTo(String endpoint) {
        return requests.stream().filter(r -> r.endpoint().equals(endpoint)).toList();
    }

    @Override
    public org.springframework.http.client.ClientHttpRequest createRequest(URI uri, HttpMethod httpMethod) {
        return new MockClientHttpRequest(httpMethod, uri) {

            @Override
            protected org.springframework.http.client.ClientHttpResponse executeInternal() {
                Recorded recorded = new Recorded(getMethod(), getURI(), HttpHeaders.readOnlyHttpHeaders(getHeaders()),
                        getBodyAsString(StandardCharsets.UTF_8));
                requests.add(recorded);
                for (Route route : routes) {
                    if (route.method().equals(recorded.method().name()) && route.endpoint().equals(recorded.endpoint())) {
                        Reply reply = route.handler().apply(recorded);
                        MockClientHttpResponse response = new MockClientHttpResponse(
                                reply.body().getBytes(StandardCharsets.UTF_8), HttpStatus.valueOf(reply.status()));
                        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                        reply.headers().forEach(response.getHeaders()::set);
                        return response;
                    }
                }
                throw new AssertionError("未注册的出站请求: " + recorded.method() + " " + recorded.uri());
            }

        };
    }

    /**
     * 创建把全部 RestClient 绑定到本后端的管理器，保留调用方传入的拦截器。
     */
    public RestClientManager restClientManager() {
        return manager(false);
    }

    /**
     * 与 {@link #restClientManager()} 相同，但会执行调用方的配置自定义器，使 {@link #profiles()} 反映其实际设置；
     * 自定义器依赖未注入协作者时应使用 {@link #restClientManager()}。
     */
    public RestClientManager restClientManagerApplyingCustomizers() {
        return manager(true);
    }

    private RestClientManager manager(boolean applyCustomizers) {
        ScriptedHttpBackend backend = this;
        return new RestClientManager() {

            @Override
            public RestClientHandle create(Consumer<RestClientProfile.RestClientProfileBuilder> customizer,
                                           ClientHttpRequestInterceptor... interceptors) {
                RestClientProfile.RestClientProfileBuilder profileBuilder = RestClientProfile.builder();
                if (applyCustomizers && customizer != null) {
                    customizer.accept(profileBuilder);
                }
                return backend.handle(profileBuilder.build(), interceptors);
            }

            @Override
            public RestClientHandle create(RestClientProfile profile, ClientHttpRequestInterceptor... interceptors) {
                return backend.handle(profile, interceptors);
            }

        };
    }

    private RestClientHandle handle(RestClientProfile profile, ClientHttpRequestInterceptor... interceptors) {
        RestClient.Builder builder = RestClient.builder().requestFactory(this);
        if (interceptors != null) {
            for (ClientHttpRequestInterceptor interceptor : interceptors) {
                if (interceptor != null) {
                    builder.requestInterceptor(interceptor);
                }
            }
        }
        RestClient client = builder.build();
        profiles.add(profile);
        return new RestClientHandle(client, profile, _ -> client);
    }

}