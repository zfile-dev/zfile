package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.model.request.EmailLoginRequest;
import im.zhaojun.zfile.module.user.service.AccountEmailCodeService;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TwoFactorAuthLoginVerifyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailLoginService {

    private final MailConfigService mailConfigService;

    private final UserAccountIdentifierService identifierService;

    private final ExternalAccountPolicy externalAccountPolicy;

    private final AccountEmailCodeService codes;

    private final LoginHumanVerificationService humanVerification;

    private final TwoFactorAuthLoginVerifyService twoFactorVerification;

    private final LoginSecurityStateService securityState;

    public boolean isEnabled() {
        MailConfigResult config = mailConfigService.getConfigResult();
        return Boolean.TRUE.equals(config.getConfigured()) && Boolean.TRUE.equals(config.getEmailLoginEnabled());
    }

    public void sendCode(String email, String requestIp) {
        requireEnabled();
        securityState.checkLoginAllowed();
        User user = findEligibleUser(email);
        if (user != null) {
            try {
                codes.send(user, user.getEmail(), AccountEmailCodePurpose.LOGIN, requestIp);
            } catch (RuntimeException e) {
                // 投递失败和限流仍使用统一响应，避免暴露投递状态。
                log.warn("登录验证码发送未完成，userId: {}", user.getId(), e);
            }
        }
    }

    public User authenticate(EmailLoginRequest request) {
        requireEnabled();
        securityState.checkLoginAllowed();
        try {
            humanVerification.verify(request);
            User user = findEligibleUser(request.getUsername());
            if (user == null) {
                throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
            }
            EmailCodeEngine.VerifiedCode verified = codes.verify(user.getId(), user.getEmail(),
                    AccountEmailCodePurpose.LOGIN, request.getCode());
            twoFactorVerification.verify(user.getId(), request.getTwoFactorCode());
            codes.consume(verified);
            securityState.onLoginSuccess();
            request.setUsername(user.getUsername());
            return user;
        } catch (BizException e) {
            if (!ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode().equals(e.getCode())) {
                securityState.onLoginFailure();
            }
            throw e;
        }
    }

    private User findEligibleUser(String email) {
        User user = identifierService.resolveLoginUser(email);
        if (!User.isEnabled(user) || UserConstant.VIRTUAL_USER_IDS.contains(user.getId())
                || !Boolean.TRUE.equals(user.getEmailVerified()) || !email.equalsIgnoreCase(user.getEmail())
                || externalAccountPolicy.isExternallyManaged(user.getId())) {
            return null;
        }
        LoginPolicy.require(user, LoginType.EMAIL);
        return user;
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw new BizException(ErrorCode.BIZ_EMAIL_LOGIN_DISABLED);
        }
    }

}