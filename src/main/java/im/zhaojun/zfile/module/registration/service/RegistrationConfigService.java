package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.registration.model.request.UpdateRegistrationConfigRequest;
import im.zhaojun.zfile.module.registration.model.result.RegistrationConfigResult;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService.TurnstileConfig;
import im.zhaojun.zfile.module.user.util.LoginEntryPathUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 注册功能配置管理。
 */
@Service
public class RegistrationConfigService {

    private static final String TURNSTILE_CONFIG_ACTION = "registration_config";

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private MailConfigService mailConfigService;

    @Resource
    private TurnstileVerifyService turnstileVerifyService;

    /**
     * 获取管理员注册配置。
     *
     * @return  注册配置
     */
    public RegistrationConfigResult getAdminConfig() {
        return buildResult(systemConfigService.getSystemConfig(), true);
    }

    /**
     * 获取前台注册配置。
     *
     * @param   entry
     *          安全登录入口
     * @return  前台注册配置
     */
    public RegistrationConfigResult getPublicConfig(String entry) {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        RegistrationConfigResult result = buildResult(config, false);
        if (!LoginEntryPathUtils.matchesSecureLoginEntry(config.getSecureLoginEntry(), entry)) {
            result.setRegistrationEnabled(false);
        }
        return result;
    }

    /**
     * 更新注册配置。
     *
     * @param   request
     *          注册配置请求
     * @param   clientIp
     *          操作管理员客户端 IP
     */
    public void updateConfig(UpdateRegistrationConfigRequest request, String clientIp) {
        SystemConfigDTO update = new SystemConfigDTO();
        applyConfig(request, clientIp, update);
        systemConfigService.updateSystemConfig(update);
    }

    private void applyConfig(UpdateRegistrationConfigRequest request, String clientIp, SystemConfigDTO update) {
        if (Boolean.TRUE.equals(request.getRegistrationEmailVerificationEnabled())
                && !Boolean.TRUE.equals(mailConfigService.getConfigResult().getConfigured())) {
            throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
        }
        update.setRegistrationEnabled(request.getRegistrationEnabled());
        update.setRegistrationEmailVerificationEnabled(request.getRegistrationEmailVerificationEnabled());
        update.setRegistrationInviteRequired(request.getRegistrationInviteRequired());
        update.setRegistrationImageCaptchaEnabled(request.getRegistrationImageCaptchaEnabled());
        update.setRegistrationEmailCodeExpireMinutes(request.getRegistrationEmailCodeExpireMinutes());
        update.setRegistrationEmailCodeResendSeconds(request.getRegistrationEmailCodeResendSeconds());
        if (Boolean.TRUE.equals(request.getRegistrationEnabled())
                || request.getRegistrationTurnstileEnabled() != null
                || request.getRegistrationTurnstileSiteKey() != null
                || request.getRegistrationTurnstileSecretKey() != null
                || request.getClearRegistrationTurnstileSecretKey() != null
                || request.getRegistrationTurnstileToken() != null) {
            applyTurnstile(request, clientIp, update);
        }
    }

    private void applyTurnstile(UpdateRegistrationConfigRequest request, String clientIp, SystemConfigDTO update) {
        SystemConfigDTO current = systemConfigService.getSystemConfig();
        TurnstileConfig currentTurnstile = new TurnstileConfig(
                Boolean.TRUE.equals(current.getRegistrationTurnstileEnabled()),
                current.getRegistrationTurnstileSiteKey(), current.getRegistrationTurnstileSecretKey());
        TurnstileConfig turnstile = new TurnstileConfig(
                request.getRegistrationTurnstileEnabled() == null
                        ? currentTurnstile.enabled()
                        : Boolean.TRUE.equals(request.getRegistrationTurnstileEnabled()),
                request.getRegistrationTurnstileSiteKey() == null
                        ? currentTurnstile.siteKey()
                        : request.getRegistrationTurnstileSiteKey(),
                resolveTurnstileSecretKey(request, current));
        if (turnstile.enabled()
                && (StringUtils.isBlank(turnstile.siteKey()) || StringUtils.isBlank(turnstile.secretKey()))) {
            throw new BizException(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID);
        }
        turnstileVerifyService.verifyConfigIfChanged(currentTurnstile, turnstile,
                request.getRegistrationTurnstileToken(), clientIp, TURNSTILE_CONFIG_ACTION);
        update.setRegistrationTurnstileEnabled(request.getRegistrationTurnstileEnabled());
        if (request.getRegistrationTurnstileSiteKey() != null) {
            update.setRegistrationTurnstileSiteKey(turnstile.siteKey());
        }
        if (Boolean.TRUE.equals(request.getClearRegistrationTurnstileSecretKey())
                || StringUtils.isNotBlank(request.getRegistrationTurnstileSecretKey())) {
            update.setRegistrationTurnstileSecretKey(turnstile.secretKey());
        }
    }

    /**
     * 校验注册已开启且请求入口匹配安全登录入口，任一不满足均按注册关闭处理，避免向错误入口暴露注册状态。
     *
     * @param   config
     *          系统配置
     * @param   entry
     *          请求入口
     */
    public void requireRegistrationAvailable(SystemConfigDTO config, String entry) {
        if (!Boolean.TRUE.equals(config.getRegistrationEnabled())
                || !LoginEntryPathUtils.matchesSecureLoginEntry(config.getSecureLoginEntry(), entry)) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED);
        }
    }

    private RegistrationConfigResult buildResult(SystemConfigDTO config, boolean includeMailState) {
        RegistrationConfigResult result = new RegistrationConfigResult();
        result.setRegistrationEnabled(Boolean.TRUE.equals(config.getRegistrationEnabled()));
        result.setRegistrationEmailVerificationEnabled(Boolean.TRUE.equals(config.getRegistrationEmailVerificationEnabled()));
        result.setRegistrationInviteRequired(Boolean.TRUE.equals(config.getRegistrationInviteRequired()));
        result.setRegistrationImageCaptchaEnabled(Boolean.TRUE.equals(config.getRegistrationImageCaptchaEnabled()));
        result.setRegistrationTurnstileEnabled(Boolean.TRUE.equals(config.getRegistrationTurnstileEnabled()));
        if (includeMailState || Boolean.TRUE.equals(config.getRegistrationTurnstileEnabled())) {
            result.setRegistrationTurnstileSiteKey(config.getRegistrationTurnstileSiteKey());
        }
        result.setRegistrationEmailCodeExpireMinutes(config.getRegistrationEmailCodeExpireMinutes());
        result.setRegistrationEmailCodeResendSeconds(config.getRegistrationEmailCodeResendSeconds());
        if (includeMailState) {
            result.setMailConfigured(mailConfigService.getConfigResult().getConfigured());
            result.setRegistrationTurnstileSecretConfigured(
                    StringUtils.isNotBlank(config.getRegistrationTurnstileSecretKey()));
        }
        return result;
    }

    private String resolveTurnstileSecretKey(UpdateRegistrationConfigRequest request,
                                              SystemConfigDTO current) {
        if (Boolean.TRUE.equals(request.getClearRegistrationTurnstileSecretKey())) {
            return "";
        }
        if (StringUtils.isNotBlank(request.getRegistrationTurnstileSecretKey())) {
            return request.getRegistrationTurnstileSecretKey();
        }
        return current.getRegistrationTurnstileSecretKey();
    }

    /**
     * 获取验证码过期分钟数；配置值缺失时抛出异常，取值范围由更新请求校验。
     *
     * @param   config
     *          系统配置
     * @return  验证码过期分钟数
     */
    public int resolveExpireMinutes(SystemConfigDTO config) {
        Integer value = config.getRegistrationEmailCodeExpireMinutes();
        if (value == null) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "注册邮箱验证码有效期配置无效: " + value);
        }
        return value;
    }

    /**
     * 获取验证码重发间隔秒数；配置值缺失时抛出异常，取值范围由更新请求校验。
     *
     * @param   config
     *          系统配置
     * @return  验证码重发间隔秒数
     */
    public int resolveResendSeconds(SystemConfigDTO config) {
        Integer value = config.getRegistrationEmailCodeResendSeconds();
        if (value == null) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "注册邮箱验证码重发间隔配置无效: " + value);
        }
        return value;
    }

}