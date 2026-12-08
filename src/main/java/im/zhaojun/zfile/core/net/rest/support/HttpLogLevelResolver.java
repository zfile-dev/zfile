package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;

/**
 * HTTP 日志级别解析工具。
 */
public final class HttpLogLevelResolver {

    private HttpLogLevelResolver() {
    }

    /**
     * 解析当前请求应使用的日志级别。
     * Profile 未显式配置时使用 {@link RestClientProfile#DEFAULT_LOG_LEVEL}。
     * 如果配置了 maxLogLevel，则取 min(resolvedLevel, maxLogLevel)。
     */
    public static HttpLogLevel resolve(RestClientProfile profile) {
        HttpLogLevel level = profile.getLogLevel();
        if (level == null) {
            level = RestClientProfile.DEFAULT_LOG_LEVEL;
        }
        HttpLogLevel maxLevel = profile.getMaxLogLevel();
        if (maxLevel != null && level.ordinal() > maxLevel.ordinal()) {
            return maxLevel;
        }
        return level;
    }

}