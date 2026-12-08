package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.request.LoginVerificationRequest;
import im.zhaojun.zfile.module.user.service.login.ImgVerifyCodeService;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImgCodeLoginVerifyService {

    private final ImgVerifyCodeService imgVerifyCodeService;

    private final SystemConfigService systemConfigService;

    private final LoginSecurityStateService loginSecurityStateService;

    /**
     * 按登录安全策略校验图形验证码。
     *
     * @param   userLoginRequest
     *          登录请求
     */
    public void verify(LoginVerificationRequest userLoginRequest) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String clientIp = loginSecurityStateService.getCurrentClientIp();
        if (!loginSecurityStateService.isImageCaptchaRequired(systemConfig, clientIp)) {
            return;
        }

        imgVerifyCodeService.checkAndRemoveCaptcha(userLoginRequest.getCaptchaUUID(), userLoginRequest.getCaptchaCode());
    }

}