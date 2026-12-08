package im.zhaojun.zfile.core.net.rest.config;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.Builder;
import lombok.Getter;

/**
 * HTTP/SOCKS 代理配置。
 *
 * <p>支持 HTTP 和 SOCKS 两种代理类型，可配置代理认证信息。</p>
 */
@Getter
@Builder(toBuilder = true)
public class ProxyConfig {

    private final boolean enabled;

    private final ProxyType type;

    private final String host;

    private final int port;

    private final String username;

    private final String password;

    /**
     * 创建一个禁用的代理配置。
     */
    public static ProxyConfig disabled() {
        return ProxyConfig.builder()
                .enabled(false)
                .type(ProxyType.NONE)
                .build();
    }

    /**
     * 根据原始参数构建代理配置，类型为空或 NONE 时返回禁用配置；类型不是 NONE / HTTP / SOCKS 之一时抛出
     * {@link ErrorCode#BIZ_NETWORK_PROXY_PARAM_INVALID}，写错的类型不会被当作不使用代理。
     *
     * @param   type
     *          代理类型字符串(NONE / HTTP / SOCKS)
     *
     * @param   host
     *          代理主机
     *
     * @param   port
     *          代理端口, 可空
     *
     * @param   username
     *          代理用户名, 可空
     *
     * @param   password
     *          代理密码, 可空
     *
     * @return  代理配置
     */
    public static ProxyConfig of(String type, String host, Integer port, String username, String password) {
        if (StringUtils.isBlank(type) || ProxyType.NONE.name().equalsIgnoreCase(type.trim())) {
            return disabled();
        }
        ProxyType proxyType;
        try {
            proxyType = ProxyType.valueOf(type.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理协议仅支持 HTTP / SOCKS", e);
        }
        return ProxyConfig.builder()
                .enabled(true)
                .type(proxyType)
                .host(host)
                .port(port == null ? 0 : port)
                .username(username)
                .password(password)
                .build();
    }

    /**
     * 判断代理是否有效启用。
     *
     * <p>需同时满足：enabled=true、有效的 host 和 port、type 不为 NONE。</p>
     */
    public boolean isEnabled() {
        if (!enabled) {
            return false;
        }
        boolean hasEndpoint = StringUtils.isNotBlank(host) && port > 0 && port <= 65535;
        return hasEndpoint && type != null && type != ProxyType.NONE;
    }

    /**
     * 判断是否配置了代理认证信息。
     */
    public boolean hasCredential() {
        return StringUtils.isNotBlank(username) && StringUtils.isNotBlank(password);
    }

    /**
     * 获取友好的代理地址显示（host:port 格式）。
     */
    public String friendlyAddress() {
        if (StringUtils.isBlank(host) || port <= 0) {
            return "-";
        }
        return host + ":" + port;
    }

}