package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.verify.impl.LoginIdentifierVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.PasswordVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TwoFactorAuthLoginVerifyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

@Slf4j
@Service
public class LoginService {

    @Resource
    private UserLoginPolicyService loginPolicies;

    @Resource
    private LoginIdentifierVerifyService loginIdentifierVerifyService;

    @Resource
    private LoginHumanVerificationService loginHumanVerificationService;

    @Resource
    private TwoFactorAuthLoginVerifyService twoFactorAuthLoginVerifyService;

    @Resource
    private PasswordVerifyService passwordVerifyService;

    @Resource
    private LoginSecurityStateService loginSecurityStateService;

    /**
     * 校验本地登录凭据并更新登录安全状态。人机验证先于账号解析，未通过人机验证的请求无法从响应区分账号是否存在；
     * 双因素认证在密码正确之后校验，不知道密码的请求无法探测账号是否启用了双因素认证。
     *
     * @param   userLoginRequest
     *          登录请求，登录标识会回填为规范用户名
     * @return  通过校验的用户
     */
    public User authenticate(UserLoginRequest userLoginRequest) {
        if (log.isDebugEnabled()) {
            log.debug("开始登录验证, 用户名: {}", userLoginRequest.getUsername());
        }

        loginSecurityStateService.checkLoginAllowed();
        User user;
        try {
            loginHumanVerificationService.verify(userLoginRequest);
            user = loginIdentifierVerifyService.verify(userLoginRequest);
            loginPolicies.requirePassword(user);
            passwordVerifyService.verify(user, userLoginRequest.getPassword());
            twoFactorAuthLoginVerifyService.verify(user.getId(), userLoginRequest.getTwoFactorCode());
            loginSecurityStateService.onLoginSuccess();
        } catch (BizException e) {
            // 人机验证密钥未配置是站点配置问题，访问者提交的凭据没有被校验，不计入失败次数
            if (!ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode().equals(e.getCode())) {
                loginSecurityStateService.onLoginFailure();
            }
            throw e;
        }

        if (log.isDebugEnabled()) {
            log.debug("用户登录验证通过, 用户名: {}", userLoginRequest.getUsername());
        }
        return user;
    }


}