package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountEmailTransactionService 单元测试")
class AccountEmailTransactionServiceTest {

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(9, "send-token", "user@example.com");

    @Mock
    private UserMapper userMapper;

    @Mock
    private AccountEmailCodeService accountEmailCodeService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private AccountEmailTransactionService accountEmailTransactionService;

    @Test
    @DisplayName("密码未变时消费验证码并绑定为已验证邮箱")
    void bind_passwordUnchanged_shouldConsumeCodeAndBindEmail() {
        when(userMapper.selectById(10)).thenReturn(user("current-hash"));

        accountEmailTransactionService.bind(10, "user@example.com", "current-hash", VERIFIED_CODE);

        InOrder inOrder = inOrder(accountEmailCodeService, userMapper);
        inOrder.verify(accountEmailCodeService).consume(VERIFIED_CODE);
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        inOrder.verify(userMapper).updateById(userCaptor.capture());
        assertEquals("user@example.com", userCaptor.getValue().getEmail());
        assertTrue(userCaptor.getValue().getEmailVerified());
    }

    @Test
    @DisplayName("校验当前密码后密码已被修改时拒绝，不消费验证码")
    void bind_passwordChanged_rejectedWithoutConsumingCode() {
        when(userMapper.selectById(10)).thenReturn(user("changed-hash"));

        BizException exception = assertThrows(BizException.class,
                () -> accountEmailTransactionService.bind(10, "user@example.com", "current-hash", VERIFIED_CODE));

        assertEquals(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY.getCode(), exception.getCode());
        verifyNoInteractions(accountEmailCodeService, auditLogService);
        verify(userMapper, never()).updateById(any(User.class));
    }

    @Test
    @DisplayName("验证码已被并发消费时不修改邮箱")
    void bind_codeConsumedConcurrently_shouldNotWrite() {
        when(userMapper.selectById(10)).thenReturn(user("current-hash"));
        BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        doThrow(invalid).when(accountEmailCodeService).consume(VERIFIED_CODE);

        assertSame(invalid, assertThrows(BizException.class,
                () -> accountEmailTransactionService.bind(10, "user@example.com", "current-hash", VERIFIED_CODE)));

        verify(userMapper, never()).updateById(any(User.class));
        verifyNoInteractions(auditLogService);
    }

    private User user(String passwordHash) {
        User user = new User();
        user.setId(10);
        user.setUsername("demo");
        user.setPassword(passwordHash);
        user.setEmailVerified(false);
        return user;
    }

}