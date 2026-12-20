package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.model.result.PasswordResetConfigResult;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.util.LoginEntryPathUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 邮箱找回密码流程编排服务。
 */
@Slf4j
@Service
public class PasswordResetService {

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private MailConfigService mailConfigService;

    @Resource
    private UserAccountIdentifierService identifierService;

    @Resource
    private AccountEmailCodeService accountEmailCodeService;

    @Resource
    private PasswordResetTransactionService passwordResetTransactionService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    /**
     * 获取找回密码公开配置。
     *
     * @param   entry
     *          安全登录入口
     * @return  找回密码配置
     */
    public PasswordResetConfigResult getConfig(String entry) {
        SystemConfigDTO config = systemConfigLoader.loadSystemConfig();
        boolean mailConfigured = Boolean.TRUE.equals(mailConfigService.getConfigResult().getConfigured());
        boolean entryMatched = LoginEntryPathUtils.matchesSecureLoginEntry(config.getSecureLoginEntry(), entry);
        return new PasswordResetConfigResult(
                Boolean.TRUE.equals(config.getPasswordResetEnabled()) && !Boolean.FALSE.equals(config.getPasswordLoginEnable())
                        && mailConfigured && entryMatched,
                mailConfigured);
    }

    /**
     * 请求密码重置验证码。无论账号是否存在均保持相同对外响应。
     *
     * @param   identifier
     *          用户名或邮箱
     * @param   entry
     *          安全登录入口
     * @param   requestIp
     *          请求 IP
     */
    public void requestCode(String identifier, String entry, String requestIp) {
        ensureEnabled(entry);
        User user = identifierService.resolveLoginUser(identifier);
        if (!User.isEnabled(user)
                || !Boolean.TRUE.equals(user.getEmailVerified()) || user.getEmail() == null) {
            return;
        }
        if (!LoginPolicy.allows(user.getLoginPolicy(), LoginType.PASSWORD)
                || externalAccountPolicy.isExternallyManaged(user.getId())) {
            return;
        }
        try {
            accountEmailCodeService.send(user, user.getEmail(),
                    AccountEmailCodePurpose.RESET_PASSWORD, requestIp);
        } catch (RuntimeException e) {
            // 请求接口必须避免通过响应差异枚举账号或验证邮箱状态。
            log.warn("密码重置邮件发送未完成，userId: {}, error: {}",
                    user.getId(), e.getClass().getSimpleName());
        }
    }

    /**
     * 校验验证码并重置密码。
     *
     * @param   identifier
     *          用户名或邮箱
     * @param   entry
     *          安全登录入口
     * @param   code
     *          邮箱验证码
     * @param   password
     *          新密码
     * @param   confirmPassword
     *          确认密码
     * @return  重置密码的用户 ID
     */
    public Integer reset(String identifier, String entry, String code,
                         String password, String confirmPassword) {
        ensureEnabled(entry);
        User user = identifierService.resolveLoginUser(identifier);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        if (!password.equals(confirmPassword)) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_NOT_SAME);
        }
        passwordResetTransactionService.requireResettable(user);
        EmailCodeEngine.VerifiedCode verifiedCode = accountEmailCodeService.verify(user.getId(), user.getEmail(),
                AccountEmailCodePurpose.RESET_PASSWORD, code);
        PasswordPolicyService.PreparedPassword prepared = passwordPolicyService.prepare(user, password);
        return passwordResetTransactionService.reset(user.getId(), verifiedCode, prepared);
    }

    private void ensureEnabled(String entry) {
        SystemConfigDTO config = systemConfigLoader.loadSystemConfig();
        if (Boolean.FALSE.equals(config.getPasswordLoginEnable()) || !Boolean.TRUE.equals(config.getPasswordResetEnabled())
                || !LoginEntryPathUtils.matchesSecureLoginEntry(config.getSecureLoginEntry(), entry)) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_RESET_DISABLED);
        }
        if (!Boolean.TRUE.equals(mailConfigService.getConfigResult().getConfigured())) {
            throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
        }
    }

}