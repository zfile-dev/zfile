package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link PasswordVerifyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordVerifyService 单元测试")
class PasswordVerifyServiceTest {

    /** md5("pwd")，无盐旧格式哈希，由 Python hashlib 独立计算。 */
    private static final String LEGACY_MD5_PWD = "9003d1df22eb4d3820015070385194c8";

    @Mock
    private UserCommandService userCommandService;

    @InjectMocks
    private PasswordVerifyService service;

    private static User user(String rawPassword, boolean enable) {
        User user = new User();
        user.setId(10);
        user.setUsername("demo");
        user.setEnable(enable);
        user.setPassword(PasswordVerifyUtils.hash(rawPassword));
        user.setSalt(PasswordVerifyUtils.NO_SALT);
        return user;
    }

    @ParameterizedTest(name = "[{index}] enable={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("密码错误时无论用户是否禁用都返回统一登录失败，不暴露禁用状态")
    void verify_passwordWrong_shouldThrowLoginError(boolean enable) {
        User user = user("right-password", enable);

        BizException exception = assertThrows(BizException.class, () -> service.verify(user, "pwd"));

        assertEquals(ErrorCode.BIZ_LOGIN_ERROR.getCode(), exception.getCode());
    }

    @Test
    @DisplayName("当前格式密码正确时应通过校验且不重新生成哈希")
    void verify_passwordMatched_shouldPass() {
        User user = user("pwd", true);

        assertDoesNotThrow(() -> service.verify(user, "pwd"));
        verifyNoInteractions(userCommandService);
    }

    @Test
    @DisplayName("旧格式密码正确时应通过校验，并以同一明文生成的当前格式哈希替换")
    void verify_legacyHashMatched_shouldUpgradeHash() {
        User user = user("pwd", true);
        user.setPassword(LEGACY_MD5_PWD);
        user.setSalt(null);

        assertDoesNotThrow(() -> service.verify(user, "pwd"));

        ArgumentCaptor<String> newHash = ArgumentCaptor.forClass(String.class);
        verify(userCommandService).upgradePasswordHash(eq(10), eq(LEGACY_MD5_PWD), newHash.capture());
        assertTrue(PasswordVerifyUtils.verify(newHash.getValue(), PasswordVerifyUtils.NO_SALT, "pwd"));
        assertFalse(PasswordVerifyUtils.needsRehash(newHash.getValue()));
    }

    @Test
    @DisplayName("已禁用用户密码正确时应提示用户已禁用，且不重新生成哈希")
    void verify_disabledUserPasswordMatched_shouldThrowUserDisabled() {
        User user = user("pwd", false);
        user.setPassword(LEGACY_MD5_PWD);
        user.setSalt(null);

        BizException exception = assertThrows(BizException.class, () -> service.verify(user, "pwd"));

        assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
        verifyNoInteractions(userCommandService);
    }

}