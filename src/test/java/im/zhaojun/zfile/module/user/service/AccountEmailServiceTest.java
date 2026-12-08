package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountEmailService 单元测试")
class AccountEmailServiceTest {

    private static final BizException EXTERNALLY_MANAGED = new BizException(ErrorCode.BIZ_FORBIDDEN);

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(9, "send-token", "user@example.com");

    private static final String EMAIL = "user@example.com";

    private static final String PASSWORD_HASH = PasswordVerifyUtils.hash("current-password");

    @Mock
    private UserMapper userMapper;

    @Mock
    private UserAccountIdentifierService identifierService;

    @Mock
    private AccountEmailCodeService accountEmailCodeService;

    @Mock
    private AccountEmailTransactionService accountEmailTransactionService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    @InjectMocks
    private AccountEmailService accountEmailService;

    @Test
    @DisplayName("当前密码正确时在事务外校验验证码，并把校验时读到的密码交给绑定事务")
    void bind_valid_shouldVerifyCodeBeforeTransaction() {
        when(userMapper.selectById(10)).thenReturn(user(PASSWORD_HASH));
        when(identifierService.normalizeEmail(" " + EMAIL)).thenReturn(EMAIL);
        when(accountEmailCodeService.verify(10, EMAIL, AccountEmailCodePurpose.BIND_EMAIL, "123456")).thenReturn(VERIFIED_CODE);

        accountEmailService.bind(10, " " + EMAIL, "123456", "current-password");

        verify(identifierService).validateAvailable("demo", EMAIL, 10);
        verify(accountEmailTransactionService).bind(10, EMAIL, PASSWORD_HASH, VERIFIED_CODE);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "wrong-password")
    @DisplayName("当前密码为空或错误时拒绝，不校验验证码")
    void bind_wrongCurrentPassword_rejectedBeforeVerifyingCode(String currentPassword) {
        when(userMapper.selectById(10)).thenReturn(user(PASSWORD_HASH));
        when(identifierService.normalizeEmail(EMAIL)).thenReturn(EMAIL);

        BizException exception = assertThrows(BizException.class,
                () -> accountEmailService.bind(10, EMAIL, "123456", currentPassword));

        assertEquals(ErrorCode.BIZ_OLD_PASSWORD_ERROR.getCode(), exception.getCode());
        verifyNoInteractions(accountEmailCodeService, accountEmailTransactionService);
    }

    @Test
    @DisplayName("没有本地密码的用户不校验当前密码")
    void bind_userWithoutPassword_skipsPasswordCheck() {
        when(userMapper.selectById(10)).thenReturn(user(null));
        when(identifierService.normalizeEmail(EMAIL)).thenReturn(EMAIL);
        when(accountEmailCodeService.verify(10, EMAIL, AccountEmailCodePurpose.BIND_EMAIL, "123456")).thenReturn(VERIFIED_CODE);

        accountEmailService.bind(10, EMAIL, "123456", null);

        verify(accountEmailTransactionService).bind(10, EMAIL, null, VERIFIED_CODE);
    }

    @Test
    @DisplayName("目标邮箱已是当前邮箱时拒绝，不校验验证码")
    void bind_sameEmail_rejectedBeforeVerifyingCode() {
        User user = user(PASSWORD_HASH);
        user.setEmail(EMAIL);
        when(userMapper.selectById(10)).thenReturn(user);
        when(identifierService.normalizeEmail(EMAIL)).thenReturn(EMAIL);

        assertThrows(BizException.class, () -> accountEmailService.bind(10, EMAIL, "123456", "current-password"));

        verifyNoInteractions(accountEmailCodeService, accountEmailTransactionService);
    }

    @Test
    @DisplayName("验证码错误时不进入绑定事务")
    void bind_wrongCode_noTransaction() {
        when(userMapper.selectById(10)).thenReturn(user(PASSWORD_HASH));
        when(identifierService.normalizeEmail(EMAIL)).thenReturn(EMAIL);
        BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        when(accountEmailCodeService.verify(10, EMAIL, AccountEmailCodePurpose.BIND_EMAIL, "000000")).thenThrow(invalid);

        assertSame(invalid, assertThrows(BizException.class,
                () -> accountEmailService.bind(10, EMAIL, "000000", "current-password")));

        verifyNoInteractions(accountEmailTransactionService);
    }

    @Test
    @DisplayName("外部目录管理的用户不能绑定邮箱")
    void bind_externallyManaged_rejected() {
        when(userMapper.selectById(10)).thenReturn(user(PASSWORD_HASH));
        doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requireLocallyManaged(10);

        BizException exception = assertThrows(BizException.class,
                () -> accountEmailService.bind(10, EMAIL, "123456", "current-password"));

        assertSame(EXTERNALLY_MANAGED, exception);
        verifyNoInteractions(accountEmailCodeService, accountEmailTransactionService);
    }

    @Test
    @DisplayName("发送绑定验证码时按规范化后的邮箱校验占用并发送")
    void sendBindCode_valid_shouldSendToNormalizedEmail() {
        User user = user(PASSWORD_HASH);
        when(userMapper.selectById(10)).thenReturn(user);
        when(identifierService.normalizeEmail(" " + EMAIL)).thenReturn(EMAIL);

        accountEmailService.sendBindCode(10, " " + EMAIL, "203.0.113.1");

        verify(identifierService).validateAvailable("demo", EMAIL, 10);
        verify(accountEmailCodeService).send(user, EMAIL, AccountEmailCodePurpose.BIND_EMAIL, "203.0.113.1");
    }

    @Test
    @DisplayName("发送绑定验证码时目标邮箱已是当前邮箱则拒绝，不发送")
    void sendBindCode_sameEmail_rejectedWithoutSending() {
        User user = user(PASSWORD_HASH);
        user.setEmail(EMAIL);
        when(userMapper.selectById(10)).thenReturn(user);
        when(identifierService.normalizeEmail(EMAIL)).thenReturn(EMAIL);

        BizException exception = assertThrows(BizException.class,
                () -> accountEmailService.sendBindCode(10, EMAIL, "203.0.113.1"));

        assertEquals(ErrorCode.BIZ_CONFLICT.getCode(), exception.getCode());
        verifyNoInteractions(accountEmailCodeService);
    }

    private User user(String passwordHash) {
        User user = new User();
        user.setId(10);
        user.setUsername("demo");
        user.setPassword(passwordHash);
        user.setSalt(PasswordVerifyUtils.NO_SALT);
        return user;
    }

}