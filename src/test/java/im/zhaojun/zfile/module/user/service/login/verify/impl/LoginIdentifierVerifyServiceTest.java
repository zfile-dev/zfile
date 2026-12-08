package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("LoginIdentifierVerifyService 单元测试")
class LoginIdentifierVerifyServiceTest {

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @InjectMocks
    private LoginIdentifierVerifyService service;

    @Test
    @DisplayName("邮箱登录标识应返回对应用户并回填规范用户名")
    void verify_emailIdentifier_shouldSetCanonicalUsername() {
        User user = new User();
        user.setUsername("demo");
        when(userAccountIdentifierService.resolveLoginUser("user@example.com")).thenReturn(user);
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("user@example.com");

        User resolved = service.verify(request);

        assertSame(user, resolved);
        assertEquals("demo", request.getUsername());
    }

    @Test
    @DisplayName("标识不存在时应返回统一登录错误")
    void verify_identifierNotFound_shouldReject() {
        when(userAccountIdentifierService.resolveLoginUser("unknown")).thenReturn(null);
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("unknown");

        BizException exception = assertThrows(BizException.class, () -> service.verify(request));

        assertEquals(ErrorCode.BIZ_LOGIN_ERROR.getCode(), exception.getCode());
    }

}