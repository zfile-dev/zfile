package im.zhaojun.zfile.core.net.rest.config;

import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import im.zhaojun.zfile.core.net.ssrf.OutboundUrlGuard;
import lombok.Builder;
import lombok.Getter;
import org.apache.hc.client5.http.DnsResolver;

import java.time.Duration;

@Getter
@Builder(toBuilder = true)
public class RestClientProfile {

    // ==================== 默认值常量 ====================

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(10);

    public static final int DEFAULT_MAX_CONN_TOTAL = 200;

    public static final int DEFAULT_MAX_CONN_PER_ROUTE = 50;

    public static final HttpLogLevel DEFAULT_LOG_LEVEL = HttpLogLevel.BASIC;

    /**
     * 默认 Body 日志最大长度（字节）。
     */
    public static final int DEFAULT_LOG_MAX_BODY = 2048;

    /**
     * 默认限流 QPS（0 表示不限流）。
     */
    public static final double DEFAULT_RATE_LIMIT_QPS = 0D;

    /**
     * 默认是否跳过 SSL 校验。
     */
    public static final boolean DEFAULT_SKIP_SSL_VERIFICATION = false;

    public static final boolean DEFAULT_FOLLOW_REDIRECTS = true;

    public static final int DEFAULT_MAX_REDIRECTS = 10;


    // ==================== 实例字段 ====================

    /**
     * 存储源 ID，用于在日志中标识调用来源，优先级高于 storageKey。
     */
    private final Long storageId;

    /**
     * 存储源 key，用于在日志中标识调用来源，当 storageId 为空时作为回退。
     */
    private final String storageKey;

    @Builder.Default
    private final Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;

    @Builder.Default
    private final Duration readTimeout = DEFAULT_READ_TIMEOUT;

    @Builder.Default
    private final int maxConnTotal = DEFAULT_MAX_CONN_TOTAL;

    @Builder.Default
    private final int maxConnPerRoute = DEFAULT_MAX_CONN_PER_ROUTE;

    /**
     * 日志级别，未指定时使用 {@link #DEFAULT_LOG_LEVEL}。
     */
    private final HttpLogLevel logLevel;

    /**
     * 日志级别上限，优先级最高。可用于限制下载、上传等大流量请求的日志输出。
     * 实际日志级别 = min(resolvedLogLevel, maxLogLevel)。
     */
    private final HttpLogLevel maxLogLevel;

    /**
     * Body 日志最大长度（字节）。
     */
    @Builder.Default
    private final int logMaxBody = DEFAULT_LOG_MAX_BODY;

    /**
     * 限流 QPS（0 或负数表示不限流）。
     */
    @Builder.Default
    private final double rateLimitQps = DEFAULT_RATE_LIMIT_QPS;

    @Builder.Default
    private final ProxyConfig proxyConfig = ProxyConfig.disabled();

    /**
     * 是否跳过 SSL 证书校验。
     */
    @Builder.Default
    private final boolean skipSslVerification = DEFAULT_SKIP_SSL_VERIFICATION;

    @Builder.Default
    private final boolean followRedirects = DEFAULT_FOLLOW_REDIRECTS;

    @Builder.Default
    private final int maxRedirects = DEFAULT_MAX_REDIRECTS;

    /**
     * 禁用响应缓存以支持大文件流式传输，避免完整响应体先读入内存。
     * 默认启用缓存，供日志等组件重复读取响应体。
     */
    private final boolean disableBuffering;

    /**
     * 自定义 DNS 解析器。
     *
     * <p>为空时使用系统默认 DNS；设置后可用于指定 DNS、内网域名映射等场景。</p>
     */
    private final DnsResolver dnsResolver;

    /**
     * 出站地址守卫。非空时重定向拦截器在初始请求与每一跳重定向前校验目标地址，
     * 仅放行公网地址，适用于目标地址来自外部输入且业务要求限制到公网的链路。
     * 管理员配置的存储、WebDAV、Webhook 和 SSO 服务支持访问内网，使用默认出站策略。
     */
    private final OutboundUrlGuard outboundUrlGuard;

    public String storageLabel() {
        if (storageId != null) {
            return String.valueOf(storageId);
        }
        return storageKey != null ? storageKey : "-";
    }

}