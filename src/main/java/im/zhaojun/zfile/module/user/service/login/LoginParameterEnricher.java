package im.zhaojun.zfile.module.user.service.login;

import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;

/**
 * 登录参数增强工具.
 *
 * @author zhaojun
 */
@Slf4j
public class LoginParameterEnricher {

    /**
     * 终端元数据 key：客户端 IP.
     */
    public static final String EXTRA_IP = "ip";

    /**
     * 终端元数据 key：User-Agent.
     */
    public static final String EXTRA_UA = "ua";

    /**
     * 终端元数据 key：登录时间（毫秒时间戳）.
     */
    public static final String EXTRA_LOGIN_TIME = "loginTime";

    /**
     * 终端元数据 key：登录方式（见 {@code LoginType}：password/passkey/sso）.
     */
    public static final String EXTRA_LOGIN_TYPE = "loginType";

    /**
     * 终端元数据 key：SSO 配置 ID。
     */
    public static final String EXTRA_SSO_PROVIDER_ID = "ssoProviderId";

    /**
     * 终端元数据 key：SSO 绑定 ID。
     */
    public static final String EXTRA_SSO_BINDING_ID = "ssoBindingId";

    private LoginParameterEnricher() {
    }

    /**
     * 向已构造的登录参数追加当前请求的终端元数据（含登录方式）.
     *
     * <p>追加 IP / UA / 登录时间 / 登录方式到终端 extra，不覆盖既有参数；发生异常时记录警告日志后跳过，保证登录主流程不受影响。
     *
     * @param   loginParameter
     *          登录链路已构造好的 Sa-Token 登录参数
     * @param   loginType
     *          登录方式（见 {@code LoginType}），为空时不写入该项
     *
     * @return  追加元数据后的同一个登录参数对象（便于链式调用）；入参为 null 时原样返回
     */
    public static SaLoginParameter enrichWithTerminalInfo(SaLoginParameter loginParameter, String loginType) {
        if (loginParameter == null) {
            return null;
        }
        try {
            String clientIp = ClientIpUtils.getClientIp();
            if (clientIp != null) {
                loginParameter.setTerminalExtra(EXTRA_IP, clientIp);
            }
            HttpServletRequest request = RequestHolder.getRequest();
            String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
            if (userAgent != null) {
                loginParameter.setTerminalExtra(EXTRA_UA, userAgent);
            }
            loginParameter.setTerminalExtra(EXTRA_LOGIN_TIME, System.currentTimeMillis());
            if (loginType != null && !loginType.isBlank()) {
                loginParameter.setTerminalExtra(EXTRA_LOGIN_TYPE, loginType);
            }
        } catch (Exception e) {
            log.warn("登录终端元数据采集失败，已跳过", e);
        }
        return loginParameter;
    }

}