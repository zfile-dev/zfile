package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.verify.impl.ImgCodeLoginVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TurnstileLoginVerifyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("登录人机验证编排")
class LoginHumanVerificationServiceTest {

    @Mock
    private ImgCodeLoginVerifyService imgCodeLoginVerifyService;

    @Mock
    private TurnstileLoginVerifyService turnstileLoginVerifyService;

    private LoginHumanVerificationService service;

    @BeforeEach
    void setUp() {
        service = new LoginHumanVerificationService(imgCodeLoginVerifyService, turnstileLoginVerifyService);
    }

    @Test
    @DisplayName("先校验图形验证码再校验 Turnstile")
    void verify_shouldUseStableOrder() {
        UserLoginRequest request = new UserLoginRequest();

        service.verify(request);

        InOrder inOrder = inOrder(imgCodeLoginVerifyService, turnstileLoginVerifyService);
        inOrder.verify(imgCodeLoginVerifyService).verify(request);
        inOrder.verify(turnstileLoginVerifyService).verify(request);
    }

    @Test
    @DisplayName("图形验证码失败时停止 Turnstile 校验并抛出原异常")
    void verify_captchaFailure_shouldStopAndRethrow() {
        UserLoginRequest request = new UserLoginRequest();
        BizException failure = new BizException(ErrorCode.BIZ_LOGIN_ERROR);
        doThrow(failure).when(imgCodeLoginVerifyService).verify(request);

        assertSame(failure, assertThrows(BizException.class, () -> service.verify(request)));

        verifyNoInteractions(turnstileLoginVerifyService);
    }

}