package im.zhaojun.zfile.core.net.rest.logging;

import org.springframework.http.HttpHeaders;

/**
 * 保存一次 HTTP 调用的底层 Wire 请求头信息，使用 ThreadLocal 进行线程隔离。
 *
 * <p>当前用于在 Apache HttpClient5 拦截器中采集最终请求头，
 * 并在 RestClientLoggingInterceptor 中优先输出这份更接近真实网络请求的头信息。</p>
 */
public final class HttpWireLogContext {

    private static final ThreadLocal<HttpHeaders> WIRE_REQUEST_HEADERS = new ThreadLocal<>();

    private HttpWireLogContext() {
    }

    /**
     * 设置当前线程的 Wire 请求头信息.
     *
     * @param   headers
     *          请求头信息，若为空或无内容则会清理上下文
     */
    public static void set(HttpHeaders headers) {
        if (headers == null || headers.isEmpty()) {
            WIRE_REQUEST_HEADERS.remove();
        } else {
            WIRE_REQUEST_HEADERS.set(headers);
        }
    }

    /**
     * 获取当前线程保存的 Wire 请求头信息.
     *
     * @return  Wire 请求头信息，可能为 null
     */
    public static HttpHeaders get() {
        return WIRE_REQUEST_HEADERS.get();
    }

    /**
     * 清理当前线程的 Wire 请求头信息.
     */
    public static void clear() {
        WIRE_REQUEST_HEADERS.remove();
    }

}