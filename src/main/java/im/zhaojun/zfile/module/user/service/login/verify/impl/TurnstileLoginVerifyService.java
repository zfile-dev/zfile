package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.request.LoginVerificationRequest;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 登录 Turnstile 校验服务。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class TurnstileLoginVerifyService {

    private final SystemConfigService systemConfigService;

    private final LoginSecurityStateService loginSecurityStateService;

    private final TurnstileVerifyService turnstileVerifyService;

    /**
     * 按登录安全策略校验 Turnstile。
     *
     * @param   userLoginRequest
     *          登录请求
     */
    public void verify(LoginVerificationRequest userLoginRequest) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        if (!loginSecurityStateService.isTurnstileRequired(systemConfig)) {
            return;
        }

        String clientIp = loginSecurityStateService.getCurrentClientIp();
        turnstileVerifyService.verify(systemConfig, userLoginRequest.getTurnstileToken(), clientIp);
    }

}