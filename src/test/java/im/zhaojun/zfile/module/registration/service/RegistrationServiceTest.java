package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.registration.model.request.RegisterUserRequest;
import im.zhaojun.zfile.module.registration.model.result.RegisterUserResult;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.result.UserRootDirectoryFailure;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import im.zhaojun.zfile.module.user.service.UserRootDirectoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationService 单元测试")
class RegistrationServiceTest {

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(7, "send-token", "user@example.com");

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword(null, "hash", new Date(), null);

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private RegistrationConfigService registrationConfigService;

    @Mock
    private RegistrationEmailCodeService registrationEmailCodeService;

    @Mock
    private RegistrationTransactionService registrationTransactionService;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @Mock
    private UserRootDirectoryService userRootDirectoryService;

    @Mock
    private UserLicensePolicy userLicensePolicy;

    @InjectMocks
    private RegistrationService registrationService;

    @Test
    @DisplayName("注册关闭时拒绝，不校验验证码也不创建用户")
    void register_disabled_shouldReject() {
        SystemConfigDTO config = enabledConfig();
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        doThrow(new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED))
                .when(registrationConfigService).requireRegistrationAvailable(config, null);

        BizException exception = assertThrows(BizException.class,
                () -> registrationService.register(request(), "127.0.0.1"));

        assertEquals(ErrorCode.BIZ_REGISTRATION_DISABLED.getCode(), exception.getCode());
        verifyNoInteractions(registrationEmailCodeService, passwordPolicyService, registrationTransactionService);
    }

    @Test
    @DisplayName("开启邮箱验证时在事务外校验去除空白的验证码，并把本次发送的校验结果与准备好的密码交给注册事务")
    void register_emailVerification_verifiesCodeBeforeTransaction() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail("USER@EXAMPLE.COM")).thenReturn("user@example.com");
        when(registrationEmailCodeService.verify("user@example.com", "123456")).thenReturn(VERIFIED_CODE);
        when(passwordPolicyService.prepare(any(User.class), eq("Strong-password-123"))).thenReturn(PREPARED);
        RegisterUserRequest request = request();
        request.setEmail("USER@EXAMPLE.COM");
        request.setEmailCode(" 123456 ");
        RegisterUserResult expected = new RegisterUserResult(10, "demo-user");
        when(registrationTransactionService.register(request, "127.0.0.1", VERIFIED_CODE, PREPARED)).thenReturn(expected);

        assertSame(expected, registrationService.register(request, "127.0.0.1"));

        verify(userAccountIdentifierService).validateAvailable("demo-user", "user@example.com", null);
    }

    @Test
    @DisplayName("未开启邮箱验证时不校验验证码，注册事务不消费验证码")
    void register_emailVerificationDisabled_skipsCode() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        when(passwordPolicyService.prepare(any(User.class), eq("Strong-password-123"))).thenReturn(PREPARED);
        RegisterUserRequest request = request();
        request.setEmailCode("123456");
        when(registrationTransactionService.register(request, "127.0.0.1", null, PREPARED))
                .thenReturn(new RegisterUserResult(10, "demo-user"));

        registrationService.register(request, "127.0.0.1");

        verifyNoInteractions(registrationEmailCodeService);
    }

    @Test
    @DisplayName("注册事务提交后创建用户目录，创建失败的存储源随注册结果返回")
    void register_afterTransaction_initializesRootDirectories() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        when(passwordPolicyService.prepare(any(User.class), eq("Strong-password-123"))).thenReturn(PREPARED);
        RegisterUserRequest request = request();
        when(registrationTransactionService.register(request, "127.0.0.1", null, PREPARED))
                .thenReturn(new RegisterUserResult(10, "demo-user"));
        List<UserRootDirectoryFailure> failures = List.of(new UserRootDirectoryFailure(3, "对象存储"));
        when(userRootDirectoryService.initializeTemplateRootDirectories(10)).thenReturn(failures);

        RegisterUserResult result = registrationService.register(request, "127.0.0.1");

        assertEquals(failures, result.getRootDirectoryFailures());
        InOrder inOrder = inOrder(registrationTransactionService, userRootDirectoryService);
        inOrder.verify(registrationTransactionService).register(request, "127.0.0.1", null, PREPARED);
        inOrder.verify(userRootDirectoryService).initializeTemplateRootDirectories(10);
    }

    @Test
    @DisplayName("两次密码不一致时拒绝，不查询用户也不创建")
    void register_passwordMismatch_rejected() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        RegisterUserRequest request = request();
        request.setConfirmPassword("Other-password-123");

        BizException exception = assertThrows(BizException.class,
                () -> registrationService.register(request, "127.0.0.1"));

        assertEquals(ErrorCode.BIZ_PASSWORD_NOT_SAME.getCode(), exception.getCode());
        verifyNoInteractions(userMapper, passwordPolicyService, registrationTransactionService);
    }

    @Test
    @DisplayName("用户名重复时拒绝，不校验验证码也不准备密码")
    void register_duplicateUsername_rejected() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userMapper.countByUsername("demo-user", null)).thenReturn(1);

        BizException exception = assertThrows(BizException.class,
                () -> registrationService.register(request(), "127.0.0.1"));

        assertEquals(ErrorCode.BIZ_REGISTRATION_USERNAME_EXIST.getCode(), exception.getCode());
        verifyNoInteractions(registrationEmailCodeService, passwordPolicyService, registrationTransactionService);
    }

    @Test
    @DisplayName("开启邮箱验证但邮箱为空时拒绝")
    void register_emailVerificationWithoutEmail_rejected() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        RegisterUserRequest request = request();
        request.setEmailCode("123456");

        BizException exception = assertThrows(BizException.class,
                () -> registrationService.register(request, "127.0.0.1"));

        assertEquals(ErrorCode.BIZ_REGISTRATION_EMAIL_REQUIRED.getCode(), exception.getCode());
        verifyNoInteractions(registrationEmailCodeService, registrationTransactionService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("开启邮箱验证但验证码为空白时拒绝")
    void register_emailVerificationWithoutCode_rejected(String emailCode) {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail("user@example.com")).thenReturn("user@example.com");
        RegisterUserRequest request = request();
        request.setEmail("user@example.com");
        request.setEmailCode(emailCode);

        BizException exception = assertThrows(BizException.class,
                () -> registrationService.register(request, "127.0.0.1"));

        assertEquals(ErrorCode.BIZ_REGISTRATION_EMAIL_REQUIRED.getCode(), exception.getCode());
        verifyNoInteractions(registrationEmailCodeService, registrationTransactionService);
    }

    @Test
    @DisplayName("验证码校验失败时不准备密码也不进入注册事务")
    void register_emailCodeRejected_noTransaction() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail("user@example.com")).thenReturn("user@example.com");
        BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        when(registrationEmailCodeService.verify("user@example.com", "123456")).thenThrow(invalid);
        RegisterUserRequest request = request();
        request.setEmail("user@example.com");
        request.setEmailCode("123456");

        assertSame(invalid, assertThrows(BizException.class,
                () -> registrationService.register(request, "127.0.0.1")));

        verifyNoInteractions(passwordPolicyService, registrationTransactionService);
    }

    @Test
    @DisplayName("用户数达到配额上限时在验证邮箱验证码和准备密码前拒绝注册")
    void register_userLimitExceeded_rejectsBeforeEmailCodeAndPassword() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationEmailVerificationEnabled(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        BizException limitExceeded = new BizException(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED);
        doThrow(limitExceeded).when(userLicensePolicy).checkCanCreateUser();

        assertSame(limitExceeded, assertThrows(BizException.class,
                () -> registrationService.register(request(), "127.0.0.1")));

        verifyNoInteractions(registrationEmailCodeService, passwordPolicyService, registrationTransactionService);
    }

    private SystemConfigDTO enabledConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setRegistrationEnabled(true);
        config.setRegistrationEmailVerificationEnabled(false);
        config.setRegistrationInviteRequired(false);
        return config;
    }

    private RegisterUserRequest request() {
        RegisterUserRequest request = new RegisterUserRequest();
        request.setUsername("demo-user");
        request.setNickname("演示用户");
        request.setPassword("Strong-password-123");
        request.setConfirmPassword("Strong-password-123");
        return request;
    }

}