package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordResetTransactionService 单元测试")
class PasswordResetTransactionServiceTest {

    private static final BizException EXTERNALLY_MANAGED = new BizException(ErrorCode.BIZ_FORBIDDEN);

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(5, "send-token", "user@example.com");

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword("old-hash", "new-hash", new Date(), null);

    @Mock
    private UserMapper userMapper;

    @Mock
    private AccountEmailCodeService accountEmailCodeService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    @InjectMocks
    private PasswordResetTransactionService passwordResetTransactionService;

    @BeforeAll
    static void initLambdaCache() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), User.class);
    }

    @Test
    @DisplayName("消费验证码后写入准备好的新密码并记录审计")
    void reset_valid_shouldConsumeCodeAndWritePassword() {
        User user = resettableUser();
        when(userMapper.selectById(10)).thenReturn(user);

        when(userMapper.update(isNull(), any(Wrapper.class))).thenReturn(1);

        assertEquals(10, passwordResetTransactionService.reset(10, VERIFIED_CODE, PREPARED));

        InOrder inOrder = inOrder(accountEmailCodeService, passwordPolicyService, userMapper);
        inOrder.verify(accountEmailCodeService).consume(VERIFIED_CODE);
        inOrder.verify(passwordPolicyService).apply(user, PREPARED);
        inOrder.verify(userMapper).update(isNull(), any(Wrapper.class));
        verify(auditLogService).success(AuditLogActionEnum.USER_UPDATE, "USER", 10, "demo", "用户通过邮箱重置密码");
    }

    @Test
    @DisplayName("验证码已被并发消费时不修改密码")
    void reset_codeConsumedConcurrently_shouldNotWrite() {
        when(userMapper.selectById(10)).thenReturn(resettableUser());
        BizException invalid = new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        doThrow(invalid).when(accountEmailCodeService).consume(VERIFIED_CODE);

        assertSame(invalid, assertThrows(BizException.class, () -> passwordResetTransactionService.reset(10, VERIFIED_CODE, PREPARED)));

        verifyNoInteractions(passwordPolicyService, auditLogService);
        verify(userMapper, never()).update(isNull(), any(Wrapper.class));
    }

    @Test
    @DisplayName("校验验证码后账号已不能重置时不消费验证码")
    void reset_userNoLongerResettable_shouldNotConsumeCode() {
        User user = resettableUser();
        user.setEnable(false);
        when(userMapper.selectById(10)).thenReturn(user);

        assertThrows(BizException.class, () -> passwordResetTransactionService.reset(10, VERIFIED_CODE, PREPARED));

        verifyNoInteractions(accountEmailCodeService, passwordPolicyService, auditLogService);
    }

    @Test
    @DisplayName("校验验证码后同一账号换成另一已验证邮箱时拒绝重置，不消费验证码或修改密码")
    void reset_emailChanged_shouldNotConsumeCodeOrWritePassword() {
        User user = resettableUser();
        user.setEmail("new@example.com");
        when(userMapper.selectById(10)).thenReturn(user);

        BizException exception = assertThrows(BizException.class,
                () -> passwordResetTransactionService.reset(10, VERIFIED_CODE, PREPARED));

        assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
        verifyNoInteractions(accountEmailCodeService, passwordPolicyService, auditLogService);
        verify(userMapper, never()).update(isNull(), any(Wrapper.class));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("notResettableUsers")
    @DisplayName("用户不存在、已禁用、邮箱未验证或没有邮箱时不能重置")
    void requireResettable_notResettable_rejected(String reason, Consumer<User> mutation) {
        User user = resettableUser();
        mutation.accept(user);

        BizException exception = assertThrows(BizException.class,
                () -> passwordResetTransactionService.requireResettable("missing".equals(reason) ? null : user));

        assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
    }

    static Stream<Arguments> notResettableUsers() {
        return Stream.of(
                Arguments.of("missing", (Consumer<User>) user -> { }),
                Arguments.of("disabled", (Consumer<User>) user -> user.setEnable(false)),
                Arguments.of("email not verified", (Consumer<User>) user -> user.setEmailVerified(false)),
                Arguments.of("no email", (Consumer<User>) user -> user.setEmail(null)));
    }

    @Test
    @DisplayName("外部目录管理的用户不能通过邮箱重置密码")
    void requireResettable_externallyManaged_rejected() {
        doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requireLocallyManaged(10);

        BizException exception = assertThrows(BizException.class,
                () -> passwordResetTransactionService.requireResettable(resettableUser()));

        assertSame(EXTERNALLY_MANAGED, exception);
    }

    private User resettableUser() {
        User user = new User();
        user.setId(10);
        user.setUsername("demo");
        user.setEnable(true);
        user.setEmail("user@example.com");
        user.setEmailVerified(true);
        user.setPassword("old-hash");
        return user;
    }

}