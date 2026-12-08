package im.zhaojun.zfile.core.net.rest.config;

import java.util.Locale;
import java.util.Set;

/**
 * RestClient 全局配置，管理所有 RestClient 共用的日志脱敏规则。
 */
public final class RestClientGlobalConfig {

    /**
     * 默认需要脱敏的请求/响应头（小写）。
     */
    private static final Set<String> DEFAULT_MASKED_HEADERS = Set.of(
            "authorization",
            "proxy-authorization",
            "cookie",
            "set-cookie"
    );

    private RestClientGlobalConfig() {
    }

    /**
     * 判断指定头是否需要脱敏。
     *
     * @param   headerName
     *          HTTP 头名称
     *
     * @return  是否需要脱敏
     */
    public static boolean isMaskedHeader(String headerName) {
        if (headerName == null) {
            return false;
        }
        String normalized = headerName.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return false;
        }
        return DEFAULT_MASKED_HEADERS.contains(normalized);
    }

}