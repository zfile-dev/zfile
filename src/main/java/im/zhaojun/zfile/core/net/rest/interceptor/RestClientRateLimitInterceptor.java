package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * HTTP 请求限流拦截器。
 *
 * <p>基于固定时间间隔限流，不累积令牌。
 * 当请求速率超过限制时，会阻塞等待直到获取到下一个时间槽。</p>
 */
@Slf4j
public class RestClientRateLimitInterceptor implements ClientHttpRequestInterceptor {

    private final RestClientProfile profile;

    /**
     * 每个请求之间的最小间隔（纳秒）
     */
    private final long intervalNanos;

    private volatile long lastRequestTime = 0;

    /**
     * 创建限流拦截器。
     *
     * @param   profile
     *          客户端配置
     */
    public RestClientRateLimitInterceptor(RestClientProfile profile) {
        this.profile = profile;
        double qps = profile.getRateLimitQps() > 0 ? profile.getRateLimitQps() : 1;
        this.intervalNanos = (long) (1_000_000_000.0 / qps);
        if (log.isDebugEnabled()) {
            log.debug("创建限流拦截器, storage={} qps={} interval={}ms",
                    profile.storageLabel(), qps, intervalNanos / 1_000_000);
        }
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        waitForNextSlot(request);
        return execution.execute(request, body);
    }

    /**
     * 等待下一个时间槽。
     */
    private void waitForNextSlot(HttpRequest request) throws IOException {
        long waitNanos;
        synchronized (this) {
            long now = System.nanoTime();
            long elapsed = now - lastRequestTime;
            waitNanos = intervalNanos - elapsed;
            if (waitNanos <= 0) {
                // 无需等待，直接更新时间并返回
                lastRequestTime = now;
                return;
            }
            // 预占时间槽
            lastRequestTime = now + waitNanos;
        }

        // 在 synchronized 外等待，不阻塞其他线程获取时间槽
        try {
            long waitMs = waitNanos / 1_000_000;
            int waitNanosRemainder = (int) (waitNanos % 1_000_000);
            if (log.isDebugEnabled()) {
                log.debug("限流等待, storage={} waitTime={}ms uri={}",
                        profile.storageLabel(), waitMs, request.getURI());
            }
            Thread.sleep(waitMs, waitNanosRemainder);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("限流等待被中断", e);
        }
    }

}