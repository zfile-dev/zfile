package im.zhaojun.zfile.module.user.util;

import im.zhaojun.zfile.core.util.StringUtils;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

/**
 * 登录入口路径解析工具类。
 *
 * @author zhaojun
 */
public final class LoginEntryPathUtils {

    private LoginEntryPathUtils() {
    }

    public static final String DEFAULT_LOGIN_PATH = "/login";

    public static final String DEFAULT_LOGIN_API_PATH = "/user/login";

    /**
     * 根据安全入口配置值解析前端登录页地址，未配置时为 {@code /login}，配置后为 {@code /login/<入口值>}。
     *
     * @param secureLoginEntry 配置的安全入口值
     * @return 对应的登录页路径
     */
    public static String resolveLoginPath(String secureLoginEntry) {
        if (StringUtils.isBlank(secureLoginEntry)) {
            return DEFAULT_LOGIN_PATH;
        }

        return DEFAULT_LOGIN_PATH + StringUtils.SLASH + secureLoginEntry;
    }

    /**
     * 根据安全入口配置值解析登录接口地址，未配置时为 {@code /user/login}，配置后为 {@code /user/login/<入口值>}。
     *
     * @param secureLoginEntry 配置的安全入口值
     * @return 对应的登录接口路径
     */
    public static String resolveLoginApiPath(String secureLoginEntry) {
        if (StringUtils.isBlank(secureLoginEntry)) {
            return DEFAULT_LOGIN_API_PATH;
        }

        return DEFAULT_LOGIN_API_PATH + StringUtils.SLASH + secureLoginEntry;
    }

    /**
     * 构造登录接口的请求映射，路径由 {@link #resolveLoginApiPath} 决定。
     *
     * @param   secureLoginEntry
     *          配置的安全入口值
     *
     * @return  登录接口的请求映射
     */
    public static RequestMappingInfo buildLoginRequestMappingInfo(String secureLoginEntry) {
        return RequestMappingInfo.paths(resolveLoginApiPath(secureLoginEntry))
                .methods(RequestMethod.POST)
                .consumes(MediaType.APPLICATION_JSON_VALUE)
                .produces(MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /**
     * 判断请求入口是否匹配安全登录入口配置。
     * 配置为 null 表示未启用安全入口，任意请求入口均可通过。
     *
     * @param   secureLoginEntry
     *          配置的安全入口值
     * @param   entry
     *          请求携带的入口值
     * @return  是否匹配
     */
    public static boolean matchesSecureLoginEntry(String secureLoginEntry, String entry) {
        return secureLoginEntry == null || StringUtils.equals(secureLoginEntry, entry);
    }

}