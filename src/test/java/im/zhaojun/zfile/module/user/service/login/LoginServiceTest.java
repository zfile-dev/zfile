package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.verify.impl.LoginIdentifierVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.PasswordVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TwoFactorAuthLoginVerifyService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("LoginService 单元测试")
class LoginServiceTest {

    @Mock
    private LoginIdentifierVerifyService loginIdentifierVerifyService;

    @Mock
    private LoginHumanVerificationService loginHumanVerificationService;

    @Mock
    private TwoFactorAuthLoginVerifyService twoFactorAuthLoginVerifyService;

    @Mock
    private PasswordVerifyService passwordVerifyService;

    @Mock
    private LoginSecurityStateService loginSecurityStateService;

    @InjectMocks
    private LoginService loginService;

    @Nested
    @DisplayName("authenticate")
    class AuthenticateTest {

        @Test
        @DisplayName("按人机验证、登录标识、密码、2FA 顺序校验解析出的用户，成功后清理安全状态并返回该用户")
        void authenticate_success_shouldClearSecurityStateAndReturnUser() {
            UserLoginRequest request = createRequest();
            User user = createUser();
            when(loginIdentifierVerifyService.verify(request)).thenReturn(user);

            User authenticated = loginService.authenticate(request);

            assertSame(user, authenticated);
            InOrder order = inOrder(loginSecurityStateService, loginIdentifierVerifyService,
                    loginHumanVerificationService, twoFactorAuthLoginVerifyService, passwordVerifyService);
            order.verify(loginSecurityStateService).checkLoginAllowed();
            order.verify(loginHumanVerificationService).verify(request);
            order.verify(loginIdentifierVerifyService).verify(request);
            order.verify(passwordVerifyService).verify(user, "pwd");
            order.verify(twoFactorAuthLoginVerifyService).verify(10, "123456");
            order.verify(loginSecurityStateService).onLoginSuccess();
            order.verifyNoMoreInteractions();
            verify(loginSecurityStateService, never()).onLoginFailure();
        }

        @ParameterizedTest
        @ValueSource(strings = {"identifier", "human", "twoFactor", "password"})
        @DisplayName("任一步骤业务校验失败时记录一次失败并停止后续校验")
        void authenticate_bizException_shouldRecordFailureAndRethrow(String stage) {
            UserLoginRequest request = createRequest();
            User user = createUser();
            BizException failure = new BizException(ErrorCode.BIZ_LOGIN_ERROR);
            switch (stage) {
                case "identifier" -> when(loginIdentifierVerifyService.verify(request)).thenThrow(failure);
                case "human" -> doThrow(failure).when(loginHumanVerificationService).verify(request);
                case "twoFactor" -> {
                    when(loginIdentifierVerifyService.verify(request)).thenReturn(user);
                    doThrow(failure).when(twoFactorAuthLoginVerifyService).verify(10, "123456");
                }
                case "password" -> {
                    when(loginIdentifierVerifyService.verify(request)).thenReturn(user);
                    doThrow(failure).when(passwordVerifyService).verify(user, "pwd");
                }
            }

            assertSame(failure, assertThrows(BizException.class, () -> loginService.authenticate(request)));

            verify(loginSecurityStateService).checkLoginAllowed();
            verify(loginSecurityStateService).onLoginFailure();
            verify(loginSecurityStateService, never()).onLoginSuccess();
            if (stage.equals("human")) {
                verifyNoInteractions(loginIdentifierVerifyService);
            }
            if (stage.equals("human") || stage.equals("identifier")) {
                verifyNoInteractions(passwordVerifyService);
            }
            if (!stage.equals("twoFactor")) {
                verifyNoInteractions(twoFactorAuthLoginVerifyService);
            }
        }

        @Test
        @DisplayName("人机验证密钥未配置时原样抛出且不计入失败")
        void authenticate_turnstileConfigInvalid_shouldNotRecordFailure() {
            UserLoginRequest request = createRequest();
            BizException failure = new BizException(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID);
            doThrow(failure).when(loginHumanVerificationService).verify(request);

            assertSame(failure, assertThrows(BizException.class, () -> loginService.authenticate(request)));

            verify(loginSecurityStateService, never()).onLoginFailure();
        }

        @Test
        @DisplayName("IP 已锁定时停止校验且不重复计入失败")
        void authenticate_ipLocked_shouldSkipVerifyServices() {
            UserLoginRequest request = createRequest();
            BizException failure = new BizException(ErrorCode.BIZ_LOGIN_IP_LOCKED);
            doThrow(failure).when(loginSecurityStateService).checkLoginAllowed();

            assertSame(failure, assertThrows(BizException.class, () -> loginService.authenticate(request)));

            verifyNoInteractions(loginIdentifierVerifyService, loginHumanVerificationService,
                    twoFactorAuthLoginVerifyService, passwordVerifyService);
            verify(loginSecurityStateService, never()).onLoginFailure();
            verify(loginSecurityStateService, never()).onLoginSuccess();
        }

        @Test
        @DisplayName("系统异常原样抛出且不计入凭据校验失败")
        void authenticate_runtimeException_shouldPropagateWithoutFailureCount() {
            UserLoginRequest request = createRequest();
            IllegalStateException failure = new IllegalStateException("验证服务不可用");
            doThrow(failure).when(loginHumanVerificationService).verify(request);

            assertSame(failure, assertThrows(IllegalStateException.class, () -> loginService.authenticate(request)));

            verifyNoInteractions(loginIdentifierVerifyService, passwordVerifyService, twoFactorAuthLoginVerifyService);
            verify(loginSecurityStateService, never()).onLoginFailure();
            verify(loginSecurityStateService, never()).onLoginSuccess();
        }

    }

    private UserLoginRequest createRequest() {
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("demo");
        request.setPassword("pwd");
        request.setTwoFactorCode("123456");
        return request;
    }

    private User createUser() {
        User user = new User();
        user.setId(10);
        user.setUsername("demo");
        return user;
    }

}