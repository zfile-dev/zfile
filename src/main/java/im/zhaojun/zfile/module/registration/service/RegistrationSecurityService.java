package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyImgResult;
import im.zhaojun.zfile.module.user.service.login.ImgVerifyCodeService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 注册请求的人机校验服务。
 */
@Service
public class RegistrationSecurityService {

    private static final String TURNSTILE_REGISTER_ACTION = "register";

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private RegistrationConfigService registrationConfigService;

    @Resource
    private ImgVerifyCodeService imgVerifyCodeService;

    @Resource
    private TurnstileVerifyService turnstileVerifyService;

    /**
     * 生成注册图片验证码。
     *
     * @param   entry
     *          安全登录入口
     * @return  图片验证码
     */
    public LoginVerifyImgResult generateCaptcha(String entry) {
        SystemConfigDTO config = loadAvailableConfig(entry);
        if (!Boolean.TRUE.equals(config.getRegistrationImageCaptchaEnabled())) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED);
        }
        return imgVerifyCodeService.generatorCaptcha();
    }

    /**
     * 校验发送注册邮件请求的人机验证信息。
     *
     * @param   entry
     *          安全登录入口
     * @param   captchaUUID
     *          图片验证码 UUID
     * @param   captchaCode
     *          图片验证码
     * @param   turnstileToken
     *          Turnstile Token
     * @param   clientIp
     *          客户端 IP
     */
    public void verifyForEmailCode(String entry, String captchaUUID, String captchaCode,
                                   String turnstileToken, String clientIp) {
        SystemConfigDTO config = loadAvailableConfig(entry);
        if (Boolean.TRUE.equals(config.getRegistrationEmailVerificationEnabled())) {
            verifyEnabledFactors(config, captchaUUID, captchaCode, turnstileToken, clientIp);
        }
    }

    /**
     * 校验最终注册请求的人机验证信息。
     *
     * @param   entry
     *          安全登录入口
     * @param   captchaUUID
     *          图片验证码 UUID
     * @param   captchaCode
     *          图片验证码
     * @param   turnstileToken
     *          Turnstile Token
     * @param   clientIp
     *          客户端 IP
     */
    public void verifyForRegistration(String entry, String captchaUUID, String captchaCode,
                                      String turnstileToken, String clientIp) {
        SystemConfigDTO config = loadAvailableConfig(entry);
        if (!Boolean.TRUE.equals(config.getRegistrationEmailVerificationEnabled())) {
            verifyEnabledFactors(config, captchaUUID, captchaCode, turnstileToken, clientIp);
        }
    }

    private void verifyEnabledFactors(SystemConfigDTO config, String captchaUUID, String captchaCode,
                                      String turnstileToken, String clientIp) {
        if (Boolean.TRUE.equals(config.getRegistrationImageCaptchaEnabled())) {
            imgVerifyCodeService.checkAndRemoveCaptcha(captchaUUID, captchaCode);
        }
        if (Boolean.TRUE.equals(config.getRegistrationTurnstileEnabled())) {
            turnstileVerifyService.verify(config.getRegistrationTurnstileSiteKey(),
                    config.getRegistrationTurnstileSecretKey(), turnstileToken,
                    clientIp, TURNSTILE_REGISTER_ACTION);
        }
    }

    private SystemConfigDTO loadAvailableConfig(String entry) {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        registrationConfigService.requireRegistrationAvailable(config, entry);
        return config;
    }

}