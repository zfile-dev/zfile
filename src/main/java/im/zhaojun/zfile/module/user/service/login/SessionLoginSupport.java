package im.zhaojun.zfile.module.user.service.login;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 登录成功后建立 Sa-Token 会话并组装登录结果的公共类.
 *
 * @author zhaojun
 */
@Component
public class SessionLoginSupport {

    @Resource
    private UserLoginPolicyService loginPolicies;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private UserService userService;

    /**
     * 登录并将会话绑定到当前请求上下文.
     *
     * @param   userId
     *          用户 ID
     * @param   sessionExpireMinutes
     *          会话有效期（分钟），null 表示使用系统默认值
     * @param   loginType
     *          登录方式（见 {@link im.zhaojun.zfile.module.user.constant.LoginType}）
     * @return  登录结果（token / isAdmin / adminLoginRedirect）
     */
    public LoginResult login(Integer userId, Integer sessionExpireMinutes, String loginType) {
        rejectAnonymousUser(userId);
        loginPolicies.checkSession(userId, loginType, null);
        StpUtil.login(userId, buildLoginParameter(sessionExpireMinutes, loginType));
        return buildLoginResult(StpUtil.getTokenInfo().getTokenValue(), userId);
    }

    /**
     * 仅创建登录会话获取 token，不绑定当前请求上下文（如 SSO 登录码兑换场景），并追加调用方提供的终端元数据。
     *
     * @param   userId
     *          用户 ID
     * @param   sessionExpireMinutes
     *          会话有效期（分钟），null 表示使用系统默认值
     * @param   loginType
     *          登录方式（见 {@link im.zhaojun.zfile.module.user.constant.LoginType}）
     * @param   terminalExtra
     *          额外终端元数据，可为 null
     * @return  登录结果（token / isAdmin / adminLoginRedirect）
     */
    public LoginResult createLoginSession(Integer userId, Integer sessionExpireMinutes, String loginType,
                                          Map<String, Object> terminalExtra) {
        rejectAnonymousUser(userId);
        SaLoginParameter loginParameter = buildLoginParameter(sessionExpireMinutes, loginType);
        Object provider = terminalExtra == null ? null : terminalExtra.get(LoginParameterEnricher.EXTRA_SSO_PROVIDER_ID);
        loginPolicies.checkSession(userId, loginType, provider instanceof Integer id ? id : null);
        if (terminalExtra != null) {
            terminalExtra.forEach((key, value) -> {
                if (key != null && value != null) {
                    loginParameter.setTerminalExtra(key, value);
                }
            });
        }
        String tokenValue = StpUtil.createLoginSession(userId, loginParameter);
        return buildLoginResult(tokenValue, userId);
    }

    private void rejectAnonymousUser(Integer userId) {
        if (UserConstant.ANONYMOUS_ID.equals(userId)) {
            throw new BizException(ErrorCode.BIZ_ANONYMOUS_USER_LOGIN_FORBIDDEN);
        }
    }

    /**
     * 构造登录参数：会话超时（经允许列表校验）+ 本次登录终端元数据（IP/UA/登录时间/登录方式）.
     *
     * @param   sessionExpireMinutes
     *          会话有效期（分钟），null 表示使用系统默认值
     * @param   loginType
     *          登录方式（见 {@link im.zhaojun.zfile.module.user.constant.LoginType}）
     * @return  Sa-Token 登录参数
     */
    SaLoginParameter buildLoginParameter(Integer sessionExpireMinutes, String loginType) {
        long timeoutSeconds = systemConfigService.calculateSessionTimeoutSeconds(sessionExpireMinutes);
        SaLoginParameter loginParameter = new SaLoginParameter().setTimeout(timeoutSeconds);
        return LoginParameterEnricher.enrichWithTerminalInfo(loginParameter, loginType);
    }

    private LoginResult buildLoginResult(String tokenValue, Integer userId) {
        boolean isAdmin = userService.isAdmin(userId);
        String adminLoginRedirect = isAdmin ? systemConfigService.getSystemConfig().getAdminLoginRedirect() : null;
        return new LoginResult(tokenValue, isAdmin, adminLoginRedirect);
    }

}