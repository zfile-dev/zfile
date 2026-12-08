package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordResetService 单元测试")
class PasswordResetServiceTest {

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(5, "send-token", "user@example.com");

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private MailConfigService mailConfigService;

    @Mock
    private UserAccountIdentifierService identifierService;

    @Mock
    private AccountEmailCodeService accountEmailCodeService;

    @Mock
    private PasswordResetTransactionService passwordResetTransactionService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    @InjectMocks
    private PasswordResetService service;

    @Nested
    @DisplayName("requestCode")
    class RequestCodeTest {

        @Test
        @DisplayName("功能默认关闭时应拒绝发送")
        void requestCode_disabled_shouldReject() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasswordResetEnabled(false);
            when(systemConfigLoader.loadSystemConfig()).thenReturn(config);

            BizException exception = assertThrows(BizException.class,
                    () -> service.requestCode("demo", "", "127.0.0.1"));

            assertEquals(ErrorCode.BIZ_PASSWORD_RESET_DISABLED.getCode(), exception.getCode());
            verify(identifierService, never()).resolveLoginUser("demo");
        }

        @Test
        @DisplayName("邮件服务未配置时应返回邮件配置错误")
        void requestCode_mailNotConfigured_shouldReject() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasswordResetEnabled(true);
            when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
            MailConfigResult mailConfig = new MailConfigResult();
            mailConfig.setConfigured(false);
            when(mailConfigService.getConfigResult()).thenReturn(mailConfig);

            BizException exception = assertThrows(BizException.class,
                    () -> service.requestCode("demo", "", "127.0.0.1"));

            assertEquals(ErrorCode.BIZ_MAIL_CONFIG_INVALID.getCode(), exception.getCode());
            verify(identifierService, never()).resolveLoginUser("demo");
        }

        @Test
        @DisplayName("账号不存在时保持成功且不发送邮件")
        void requestCode_userNotFound_shouldNotSendMail() {
            mockEnabled();
            when(identifierService.resolveLoginUser("unknown")).thenReturn(null);

            service.requestCode("unknown", "entry", "127.0.0.1");

            verify(accountEmailCodeService, never()).send(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
        }

        @Test
        @DisplayName("已验证邮箱用户应发送重置验证码")
        void requestCode_verifiedEmail_shouldSendCode() {
            mockEnabled();
            User user = new User();
            user.setId(10);
            user.setEnable(true);
            user.setEmail("user@example.com");
            user.setEmailVerified(true);
            when(identifierService.resolveLoginUser("demo")).thenReturn(user);

            service.requestCode("demo", "entry", "127.0.0.1");

            verify(accountEmailCodeService).send(user, "user@example.com",
                    AccountEmailCodePurpose.RESET_PASSWORD, "127.0.0.1");
        }

        @Test
        @DisplayName("外部目录管理的用户请求重置密码时保持成功且不发送邮件")
        void requestCode_externallyManaged_shouldNotSendMail() {
            mockEnabled();
            User user = new User();
            user.setId(10);
            user.setEnable(true);
            user.setEmail("user@example.com");
            user.setEmailVerified(true);
            when(identifierService.resolveLoginUser("demo")).thenReturn(user);
            when(externalAccountPolicy.isExternallyManaged(10)).thenReturn(true);

            service.requestCode("demo", "entry", "127.0.0.1");

            verify(accountEmailCodeService, never()).send(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
        }

    }

    @Nested
    @DisplayName("reset")
    class ResetTest {

        private User user;

        @BeforeEach
        void setUpUser() {
            mockEnabled();
            user = new User();
            user.setId(10);
            user.setEmail("user@example.com");
            when(identifierService.resolveLoginUser("demo")).thenReturn(user);
        }

        @Test
        @DisplayName("在事务外校验验证码并准备新密码，再由事务写入")
        void reset_valid_shouldVerifyAndPrepareBeforeTransaction() {
            PasswordPolicyService.PreparedPassword prepared =
                    new PasswordPolicyService.PreparedPassword(null, "new-hash", new Date(), null);
            when(accountEmailCodeService.verify(10, "user@example.com", AccountEmailCodePurpose.RESET_PASSWORD, "123456"))
                    .thenReturn(VERIFIED_CODE);
            when(passwordPolicyService.prepare(user, "Strong-password-1")).thenReturn(prepared);
            when(passwordResetTransactionService.reset(10, VERIFIED_CODE, prepared)).thenReturn(10);

            assertEquals(10, service.reset("demo", "entry", "123456", "Strong-password-1", "Strong-password-1"));

            InOrder inOrder = inOrder(passwordResetTransactionService, accountEmailCodeService);
            inOrder.verify(passwordResetTransactionService).requireResettable(user);
            inOrder.verify(accountEmailCodeService).verify(10, "user@example.com",
                    AccountEmailCodePurpose.RESET_PASSWORD, "123456");
        }

        @Test
        @DisplayName("两次密码不一致时拒绝，不校验验证码")
        void reset_passwordMismatch_rejectedBeforeVerifyingCode() {
            BizException exception = assertThrows(BizException.class,
                    () -> service.reset("demo", "entry", "123456", "Strong-password-1", "Other-password-1"));

            assertEquals(ErrorCode.BIZ_PASSWORD_NOT_SAME.getCode(), exception.getCode());
            verifyNoInteractions(accountEmailCodeService, passwordPolicyService, passwordResetTransactionService);
        }

        @Test
        @DisplayName("账号不能重置密码时拒绝，不校验验证码")
        void reset_notResettable_rejectedBeforeVerifyingCode() {
            BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
            doThrow(invalid).when(passwordResetTransactionService).requireResettable(user);

            assertSame(invalid, assertThrows(BizException.class,
                    () -> service.reset("demo", "entry", "123456", "Strong-password-1", "Strong-password-1")));

            verifyNoInteractions(accountEmailCodeService, passwordPolicyService);
        }

        @Test
        @DisplayName("验证码错误时不准备密码也不进入重置事务")
        void reset_wrongCode_noTransaction() {
            BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
            when(accountEmailCodeService.verify(10, "user@example.com", AccountEmailCodePurpose.RESET_PASSWORD, "000000"))
                    .thenThrow(invalid);

            assertSame(invalid, assertThrows(BizException.class,
                    () -> service.reset("demo", "entry", "000000", "Strong-password-1", "Strong-password-1")));

            verifyNoInteractions(passwordPolicyService);
            verify(passwordResetTransactionService, never()).reset(anyInt(), any(), any());
        }

    }

    private void mockEnabled() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setPasswordResetEnabled(true);
        config.setSecureLoginEntry("entry");
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        MailConfigResult mailConfig = new MailConfigResult();
        mailConfig.setConfigured(true);
        when(mailConfigService.getConfigResult()).thenReturn(mailConfig);
    }

}