package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.registration.model.request.RegisterUserRequest;
import im.zhaojun.zfile.module.registration.model.result.RegisterUserResult;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationTransactionService 单元测试")
class RegistrationTransactionServiceTest {

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(7, "send-token", "user@example.com");

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword(null, "hash", new Date(), null);

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private RegistrationEmailCodeService registrationEmailCodeService;

    @Mock
    private RegistrationInviteService registrationInviteService;

    @Mock
    private UserCommandService userCommandService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private RegistrationTransactionService registrationTransactionService;

    @Test
    @DisplayName("邮箱和邀请码模式下应消费凭证，并以新用户模板创建写入准备好的密码的用户")
    void register_emailAndInvite_shouldConsumeCredentialsAndCreateFromTemplate() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationInviteRequired(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail("USER@EXAMPLE.COM")).thenReturn("user@example.com");
        stubInsertFromTemplate(10);

        RegisterUserRequest request = request();
        request.setEmail("USER@EXAMPLE.COM");
        request.setInviteCode("ABCDEFGH23456789");

        RegisterUserResult result = registrationTransactionService.register(request, "127.0.0.1", VERIFIED_CODE, PREPARED);

        assertEquals(10, result.getUserId());
        verify(registrationEmailCodeService).consume(VERIFIED_CODE);
        verify(registrationInviteService).consume("ABCDEFGH23456789", 10,
                "user@example.com", "127.0.0.1");
        User saved = insertedUser();
        assertEquals(true, saved.getEmailVerified());
        verify(passwordPolicyService).apply(saved, PREPARED);
        verify(auditLogService).success(AuditLogActionEnum.USER_CREATE, "USER", 10, "demo-user", "用户自主注册",
                Map.of("emailVerified", true, "inviteRequired", true));
    }

    @Test
    @DisplayName("校验后验证码已被消费时不创建用户")
    void register_emailCodeConsumedConcurrently_noUserCreated() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        when(userAccountIdentifierService.normalizeEmail("user@example.com")).thenReturn("user@example.com");
        BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        doThrow(invalid).when(registrationEmailCodeService).consume(VERIFIED_CODE);
        RegisterUserRequest request = request();
        request.setEmail("user@example.com");

        BizException exception = assertThrows(BizException.class,
                () -> registrationTransactionService.register(request, "127.0.0.1", VERIFIED_CODE, PREPARED));

        assertSame(invalid, exception);
        verifyNoInteractions(userCommandService, auditLogService);
    }

    @Test
    @DisplayName("没有已校验的验证码且不要求邀请码时创建用户，邮箱不标记已验证，也不消费凭证")
    void register_plainMode_createsUnverifiedUser() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        when(userAccountIdentifierService.normalizeEmail(null)).thenReturn(null);
        stubInsertFromTemplate(11);
        RegisterUserRequest request = request();
        request.setUsername("  demo-user  ");
        request.setNickname("  ");
        request.setInviteCode("IGNORED");

        RegisterUserResult result = registrationTransactionService.register(request, "127.0.0.1", null, PREPARED);

        assertEquals(11, result.getUserId());
        assertEquals("demo-user", result.getUsername());
        User saved = insertedUser();
        assertEquals("demo-user", saved.getUsername());
        assertEquals("demo-user", saved.getNickname());
        assertEquals(false, saved.getEmailVerified());
        verifyNoInteractions(registrationEmailCodeService, registrationInviteService);
        verify(auditLogService).success(AuditLogActionEnum.USER_CREATE, "USER", 11, "demo-user", "用户自主注册",
                Map.of("emailVerified", false, "inviteRequired", false));
    }

    @Test
    @DisplayName("昵称去除首尾空白后保存")
    void register_nickname_trimmed() {
        when(systemConfigLoader.loadSystemConfig()).thenReturn(enabledConfig());
        when(userAccountIdentifierService.normalizeEmail(null)).thenReturn(null);
        stubInsertFromTemplate(12);
        RegisterUserRequest request = request();
        request.setNickname("  演示  ");

        registrationTransactionService.register(request, "127.0.0.1", null, PREPARED);

        assertEquals("演示", insertedUser().getNickname());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    @DisplayName("需要邀请码但未提供时拒绝并且不消费邀请码")
    void register_inviteRequiredButBlank_rejected(String inviteCode) {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationInviteRequired(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail(null)).thenReturn(null);
        stubInsertFromTemplate(13);
        RegisterUserRequest request = request();
        request.setInviteCode(inviteCode);

        BizException exception = assertThrows(BizException.class,
                () -> registrationTransactionService.register(request, "127.0.0.1", null, PREPARED));

        assertEquals(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED.getCode(), exception.getCode());
        verifyNoInteractions(registrationInviteService, auditLogService);
    }

    @Test
    @DisplayName("邀请码被拒绝时向外抛出且不写注册审计")
    void register_inviteRejected_noAudit() {
        SystemConfigDTO config = enabledConfig();
        config.setRegistrationInviteRequired(true);
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        when(userAccountIdentifierService.normalizeEmail(null)).thenReturn(null);
        stubInsertFromTemplate(13);
        BizException rejected = new BizException(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED);
        doThrow(rejected).when(registrationInviteService).consume(eq("CODE"), eq(13), eq(null), eq("127.0.0.1"));
        RegisterUserRequest request = request();
        request.setInviteCode("CODE");

        assertSame(rejected, assertThrows(BizException.class,
                () -> registrationTransactionService.register(request, "127.0.0.1", null, PREPARED)));

        verifyNoInteractions(auditLogService);
    }

    private void stubInsertFromTemplate(int newUserId) {
        when(userCommandService.insertFromTemplate(eq(UserConstant.NEW_USER_TEMPLATE_ID), any(User.class)))
                .thenAnswer(invocation -> {
                    User user = invocation.getArgument(1);
                    user.setId(newUserId);
                    return user;
                });
    }

    private User insertedUser() {
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userCommandService).insertFromTemplate(eq(UserConstant.NEW_USER_TEMPLATE_ID), userCaptor.capture());
        return userCaptor.getValue();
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