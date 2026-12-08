package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.service.login.ImgVerifyCodeService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationSecurityService 单元测试")
class RegistrationSecurityServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private RegistrationConfigService registrationConfigService;

    @Mock
    private ImgVerifyCodeService imgVerifyCodeService;

    @Mock
    private TurnstileVerifyService turnstileVerifyService;

    @InjectMocks
    private RegistrationSecurityService registrationSecurityService;

    @Nested
    @DisplayName("verify")
    class VerifyTest {

        @Test
        @DisplayName("图片验证码和 Turnstile 启用时应同时校验")
        void verify_allEnabled_shouldVerifyBoth() {
            SystemConfigDTO config = enabledConfig();
            config.setRegistrationImageCaptchaEnabled(true);
            config.setRegistrationTurnstileEnabled(true);
            config.setRegistrationTurnstileSiteKey("site-key");
            config.setRegistrationTurnstileSecretKey("secret-key");
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            registrationSecurityService.verifyForRegistration("secure-entry", "captcha-uuid", "ABCD",
                    "turnstile-token", "10.0.0.8");

            verify(imgVerifyCodeService).checkAndRemoveCaptcha("captcha-uuid", "ABCD");
            verify(turnstileVerifyService).verify("site-key", "secret-key",
                    "turnstile-token", "10.0.0.8", "register");
        }

        @Test
        @DisplayName("人机校验关闭时不应调用验证码服务")
        void verify_securityDisabled_shouldSkipVerification() {
            SystemConfigDTO config = enabledConfig();
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            registrationSecurityService.verifyForRegistration(null, null, null, null, "10.0.0.8");

            verify(imgVerifyCodeService, never()).checkAndRemoveCaptcha(null, null);
            verify(turnstileVerifyService, never()).verify(null, null, null, "10.0.0.8", "register");
        }

        @Test
        @DisplayName("注册不可用时不应消耗图片验证码")
        void verify_registrationUnavailable_shouldNotConsumeCaptcha() {
            SystemConfigDTO config = enabledConfig();
            config.setRegistrationImageCaptchaEnabled(true);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            doThrow(new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED))
                    .when(registrationConfigService).requireRegistrationAvailable(config, "entry");

            assertThrows(BizException.class,
                    () -> registrationSecurityService.verifyForRegistration(
                            "entry", "captcha-uuid", "ABCD", null, "10.0.0.8"));

            verify(imgVerifyCodeService, never()).checkAndRemoveCaptcha("captcha-uuid", "ABCD");
        }

        @Test
        @DisplayName("启用邮箱验证时应只在发送邮件前校验")
        void verify_emailVerificationEnabled_shouldOnlyVerifyEmailCodeRequest() {
            SystemConfigDTO config = enabledConfig();
            config.setRegistrationEmailVerificationEnabled(true);
            config.setRegistrationImageCaptchaEnabled(true);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            registrationSecurityService.verifyForEmailCode(null, "captcha-uuid", "ABCD",
                    null, "10.0.0.8");
            registrationSecurityService.verifyForRegistration(null, "other-uuid", "EFGH",
                    null, "10.0.0.8");

            verify(imgVerifyCodeService).checkAndRemoveCaptcha("captcha-uuid", "ABCD");
            verify(imgVerifyCodeService, never()).checkAndRemoveCaptcha("other-uuid", "EFGH");
        }

    }

    private SystemConfigDTO enabledConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setRegistrationEnabled(true);
        config.setRegistrationImageCaptchaEnabled(false);
        config.setRegistrationTurnstileEnabled(false);
        return config;
    }

}