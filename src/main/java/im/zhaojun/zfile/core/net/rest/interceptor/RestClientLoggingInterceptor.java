package im.zhaojun.zfile.core.net.rest.interceptor;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientGlobalConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.support.HttpLogLevelResolver;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import im.zhaojun.zfile.core.net.rest.logging.BodyLogFormatter;
import im.zhaojun.zfile.core.net.rest.logging.BodyLogFormatter.BodyLogResult;
import im.zhaojun.zfile.core.net.rest.logging.HttpWireLogContext;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * 按配置的日志级别记录 HTTP 请求和响应。
 */
@Slf4j
@RequiredArgsConstructor
public class RestClientLoggingInterceptor implements ClientHttpRequestInterceptor {

    private final RestClientProfile profile;

    private static final String INDENT = "    ";

    private static final String SEPARATOR = "--------------------------------------------------------";

    /**
     * 拦截请求并记录日志。
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        HttpLogLevel level = HttpLogLevelResolver.resolve(profile);
        // Wire 请求头采集按客户端创建时的日志级别安装，运行期调低级别后不会再被读取，因此每次请求结束都要清理
        try {
            if (level == HttpLogLevel.NONE) {
                return execution.execute(request, body);
            }
            long start = System.nanoTime();
            try {
                ClientHttpResponse response = execution.execute(request, body);
                logExchange(request, body, response, level, Duration.ofNanos(System.nanoTime() - start));
                return response;
            } catch (IOException ex) {
                logException(request, body, level, Duration.ofNanos(System.nanoTime() - start), ex);
                throw ex;
            }
        } finally {
            HttpWireLogContext.clear();
        }
    }

    /**
     * 记录正常的请求/响应交换日志。
     */
    private void logExchange(HttpRequest request, byte[] body, ClientHttpResponse response,
                             HttpLogLevel level, Duration duration) throws IOException {
        StringBuilder builder = new StringBuilder(512);

        if (level == HttpLogLevel.BASIC) {
            appendBasicLine(builder, request, response, duration);
        } else {
            appendHeadline(builder);
            builder.append(System.lineSeparator()).append(SEPARATOR);
            appendRequestPart(builder, request, body, level);
            appendResponsePart(builder, response, level, duration);
            builder.append(System.lineSeparator()).append(SEPARATOR);
        }

        log.info(builder.toString());
    }

    /**
     * 记录请求异常日志。
     */
    private void logException(HttpRequest request, byte[] body, HttpLogLevel level,
                              Duration duration, IOException ex) {
        StringBuilder builder = new StringBuilder(256);

        if (level == HttpLogLevel.BASIC) {
            appendBasicErrorLine(builder, request, duration, ex);
        } else {
            appendHeadline(builder);
            builder.append(System.lineSeparator()).append(SEPARATOR);
            appendRequestPart(builder, request, body, level);
            builder.append(System.lineSeparator()).append(System.lineSeparator());
            builder.append("Response: status=ERROR duration=")
                    .append(duration.toMillis()).append("ms message=")
                    .append(ex.getMessage());
            builder.append(System.lineSeparator()).append(SEPARATOR);
        }

        log.warn(builder.toString(), ex);
    }

    /**
     * 追加 BASIC 级别单行日志（正常响应）。
     * 格式：[RestClient] storage=xxx [非默认配置] | GET url -> 200 (781ms)
     */
    private void appendBasicLine(StringBuilder builder, HttpRequest request,
                                 ClientHttpResponse response, Duration duration) throws IOException {
        appendBasicPrefix(builder, request);
        builder.append(" -> ")
                .append(response.getStatusCode().value())
                .append(" (")
                .append(duration.toMillis())
                .append("ms)");
    }

    /**
     * 追加 BASIC 级别单行日志（异常响应）。
     * 格式：[RestClient] storage=xxx [非默认配置] | GET url -> ERROR (781ms) message
     */
    private void appendBasicErrorLine(StringBuilder builder, HttpRequest request,
                                      Duration duration, IOException ex) {
        appendBasicPrefix(builder, request);
        builder.append(" -> ERROR (")
                .append(duration.toMillis())
                .append("ms) ")
                .append(ex.getMessage());
    }

    /**
     * 追加 BASIC 级别日志公共前缀。
     * 格式：[RestClient] storage=xxx [非默认配置] | GET url
     */
    private void appendBasicPrefix(StringBuilder builder, HttpRequest request) {
        appendHeadline(builder);
        builder.append(" | ")
                .append(request.getMethod())
                .append(" ")
                .append(LogSanitizer.sanitize(request.getURI().toString()));
    }

    /**
     * 追加日志首行（存储源 + 非默认配置）。
     */
    private void appendHeadline(StringBuilder builder) {
        builder.append("[RestClient] storage=").append(profile.storageLabel());
        appendNonDefaultConfig(builder);
    }

    /**
     * 追加非默认配置信息（代理、skipSsl、重定向）。
     * 只有与默认值不同时才输出，减少日志冗余。
     */
    private void appendNonDefaultConfig(StringBuilder builder) {
        ProxyConfig proxyConfig = profile.getProxyConfig();
        if (proxyConfig != null && proxyConfig.isEnabled()) {
            builder.append(" proxy=")
                    .append(proxyConfig.getType().name())
                    .append("(")
                    .append(proxyConfig.friendlyAddress())
                    .append(")");
        }

        if (profile.isSkipSslVerification()) {
            builder.append(" skipSsl=true");
        }

        // 重定向：默认 follow(10)，不跟随或次数不同时显示
        if (!profile.isFollowRedirects()) {
            builder.append(" redirect=disabled");
        } else if (profile.getMaxRedirects() != RestClientProfile.DEFAULT_MAX_REDIRECTS) {
            builder.append(" redirect=follow(").append(profile.getMaxRedirects()).append(")");
        }
    }

    /**
     * 追加请求部分日志（仅 HEADERS/BODY 级别调用）。
     */
    private void appendRequestPart(StringBuilder builder, HttpRequest request, byte[] body,
                                   HttpLogLevel level) {
        builder.append(System.lineSeparator())
                .append("Request: ")
                .append(request.getMethod())
                .append(" ")
                .append(LogSanitizer.sanitize(request.getURI().toString()));

        // 优先使用 Apache 层采集到的 Wire 请求头，保证与实际发出的请求头一致
        HttpHeaders headers = HttpWireLogContext.get();
        if (headers == null || headers.isEmpty()) {
            headers = request.getHeaders();
        }
        appendHeaders(builder, "Request-Headers", headers);
        if (level == HttpLogLevel.BODY) {
            MediaType mediaType = headers.getContentType();
            BodyLogResult result = BodyLogFormatter.format(body, mediaType, profile);
            appendBody(builder, "Request-Body", result);
        }
    }

    /**
     * 追加响应部分日志（仅 HEADERS/BODY 级别调用）。
     */
    private void appendResponsePart(StringBuilder builder, ClientHttpResponse response,
                                    HttpLogLevel level, Duration duration) throws IOException {
        // HEADERS 级别时需要空行分隔（BODY 的 appendBody 尾部已有空行）
        if (level == HttpLogLevel.HEADERS) {
            builder.append(System.lineSeparator());
        }
        builder.append(System.lineSeparator())
                .append("Response: status=")
                .append(response.getStatusCode().value())
                .append(" duration=")
                .append(duration.toMillis())
                .append("ms");

        HttpHeaders headers = response.getHeaders();
        appendHeaders(builder, "Response-Headers", headers);

        if (level == HttpLogLevel.BODY) {
            // 禁用缓冲时跳过响应体日志，避免消耗流导致业务代码无法读取
            if (profile.isDisableBuffering()) {
                builder.append(System.lineSeparator())
                        .append(INDENT)
                        .append("Response-Body(skipped, buffering disabled)");
                return;
            }
            byte[] responseBody = StreamUtils.copyToByteArray(response.getBody());
            MediaType mediaType = headers.getContentType();
            BodyLogResult result = BodyLogFormatter.format(responseBody, mediaType, profile);
            appendBody(builder, "Response-Body", result);
        }
    }

    /**
     * 追加 HTTP 头日志。
     */
    private void appendHeaders(StringBuilder builder, String title, HttpHeaders headers) {
        builder.append(System.lineSeparator())
                .append(title)
                .append(":");
        if (headers == null || headers.isEmpty()) {
            builder.append(System.lineSeparator()).append(INDENT).append("-");
            return;
        }
        headers.forEach((key, values) -> {
            builder.append(System.lineSeparator())
                    .append(INDENT)
                    .append(key)
                    .append(": ")
                    .append(formatHeaderValues(key, values));
        });
    }

    /**
     * 追加请求/响应体日志。
     */
    private void appendBody(StringBuilder builder, String title, BodyLogResult result) {
        int max = Math.max(profile.getLogMaxBody(), 0);
        int loggedBytes = result.length();
        if (result.truncated() && max > 0) {
            loggedBytes = max;
        }

        builder.append(System.lineSeparator())
                .append(title)
                .append("(")
                .append(result.mode())
                .append(", ")
                .append(result.length())
                .append(" bytes");
        if (result.truncated()) {
            builder.append(", truncated");
            if (loggedBytes > 0 && loggedBytes < result.length()) {
                builder.append(", logged=")
                        .append(loggedBytes)
                        .append(" bytes");
            }
        }
        builder.append("):")
                .append(System.lineSeparator())
                .append(INDENT)
                .append(result.payload())
                .append(System.lineSeparator());
    }

    /**
     * 格式化 HTTP 头值，根据全局配置的脱敏头列表进行脱敏。
     */
    private String formatHeaderValues(String headerName, List<String> values) {
        if (RestClientGlobalConfig.isMaskedHeader(headerName)) {
            return "***";
        }
        return values == null || values.isEmpty() ? "" : StringUtils.join(",", values);
    }

}