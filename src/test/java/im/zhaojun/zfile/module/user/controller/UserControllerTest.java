package im.zhaojun.zfile.module.user.controller;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyStateResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyLoginConfigResult;
import im.zhaojun.zfile.module.user.model.result.SessionConfigResult;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.module.user.service.login.SessionLoginSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserController 控制器测试")
class UserControllerTest {

    @Mock
    private UserService userService;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @Mock
    private LoginService loginService;

    @Mock
    private LoginSecurityStateService loginSecurityStateService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private PasskeyLoginService passkeyLoginService;

    @Mock
    private PasswordTransferCryptoService passwordTransferCryptoService;

    @Mock
    private SessionLoginSupport sessionLoginSupport;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @InjectMocks
    private UserController controller;

    @Nested
    @DisplayName("validateLoginEntry")
    class ValidateLoginEntryTest {

        @Test
        @DisplayName("安全登录入口匹配时返回成功")
        void validateLoginEntry_matched_shouldSuccess() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig("secret", false, false, null));

            AjaxJson<Void> result = controller.validateLoginEntry("secret");

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
        }

        @Test
        @DisplayName("安全登录入口不匹配时返回错误")
        void validateLoginEntry_mismatch_shouldReturnError() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig("secret", false, false, null));

            BizException exception = assertThrows(BizException.class, () -> controller.validateLoginEntry("bad"));

            assertEquals(ErrorCode.BIZ_NOT_FOUND.getCode(), exception.getCode());
            assertEquals("安全登录入口不正确", exception.getMessage());
        }

    }

    @Nested
    @DisplayName("doLogin")
    class DoLoginTest {

        @Test
        @DisplayName("密码登录应经公共支撑建会话并回填密码过期标记")
        void doLogin_success_shouldLoginViaSessionLoginSupport() {
            UserLoginRequest request = new UserLoginRequest();
            request.setUsername("admin");
            request.setPassword("123456");
            request.setSessionExpireMinutes(30);
            User user = new User();
            user.setId(1);
            user.setUsername("admin");
            LoginResult loginResult = new LoginResult("token-abc", true, "/admin/storage");
            when(passwordTransferCryptoService.decryptIfEncrypted("123456")).thenReturn("plain");
            when(loginService.authenticate(request)).thenReturn(user);
            when(sessionLoginSupport.login(1, 30, LoginType.PASSWORD)).thenReturn(loginResult);
            when(passwordPolicyService.isPasswordExpired(user)).thenReturn(true);

            AjaxJson<LoginResult> result = controller.doLogin(request);

            assertEquals("plain", request.getPassword());
            assertTrue(result.getData().isPasswordExpired());
        }

    }

    @Nested
    @DisplayName("getSessionConfig")
    class GetSessionConfigTest {

        @Test
        @DisplayName("返回经过校验的会话配置，不在控制器分配默认值")
        void getSessionConfig_shouldUseRequiredConfig() {
            SystemConfigDTO config = systemConfig(null, false, false, List.of(0, 45));
            config.setSessionExpireDefault(45);
            when(systemConfigService.requireSessionConfig()).thenReturn(config);

            AjaxJson<SessionConfigResult> result = controller.getSessionConfig();

            assertEquals(List.of(0, 45), result.getData().getExpireOptions());
            assertEquals(45, result.getData().getExpireDefault());
        }

    }

    @Nested
    @DisplayName("loginVerifyMode")
    class LoginVerifyModeTest {

        @ParameterizedTest(name = "[{index}] {0} -> {2}")
        @CsvSource(value = {"demo@example.com, demo, demo", "ghost@example.com, NIL, ghost@example.com"},
                nullValues = "NIL")
        @DisplayName("登录标识解析到用户时按用户名查询验证状态，未解析到时按原标识查询")
        void loginVerifyMode_resolvesIdentifierToUsername(String identifier, String resolvedUsername,
                                                          String expectedUsername) {
            User user = null;
            if (resolvedUsername != null) {
                user = new User();
                user.setUsername(resolvedUsername);
            }
            when(userAccountIdentifierService.resolveLoginUser(identifier)).thenReturn(user);

            controller.loginVerifyMode(identifier);

            verify(loginSecurityStateService).buildVerifyState(expectedUsername);
        }

    }

    @Nested
    @DisplayName("passkey")
    class PasskeyTest {

        @Test
        @DisplayName("入口不匹配时不返回 Passkey 登录配置")
        void getPasskeyLoginConfig_entryMismatch_shouldReturnError() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig("secret", true, true, null));

            BizException exception = assertThrows(BizException.class, () -> controller.getPasskeyLoginConfig("bad"));

            assertEquals(ErrorCode.BIZ_NOT_FOUND.getCode(), exception.getCode());
            assertEquals("安全登录入口不正确", exception.getMessage());
        }

        @ParameterizedTest
        @CsvSource({"true,true,true", "true,false,false", "false,true,false"})
        @DisplayName("自动登录仅在 Passkey 登录启用且开启自动登录时生效")
        void getPasskeyLoginConfig_matched_autoLoginRequiresPasskeyEnabled(boolean passkeyEnabled,
                                                                          boolean autoLogin,
                                                                          boolean expectedAutoLogin) {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig("secret", passkeyEnabled, autoLogin, null));
            when(passkeyLoginService.isPasskeyEnabled()).thenReturn(passkeyEnabled);

            AjaxJson<PasskeyLoginConfigResult> result = controller.getPasskeyLoginConfig("secret");

            assertEquals(passkeyEnabled, result.getData().getEnable());
            assertEquals(expectedAutoLogin, result.getData().getAutoLogin());
        }

        @Test
        @DisplayName("未输入用户名时应发起无用户名 Passkey 登录")
        void startPasskeyLogin_usernameBlank_shouldUseUserless() {
            PasskeyAssertionOptionsResult options = new PasskeyAssertionOptionsResult();
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig(null, true, false, null));
            when(passkeyLoginService.startAssertionUserless()).thenReturn(options);

            AjaxJson<PasskeyAssertionOptionsResult> result = controller.startPasskeyLogin("", "");

            assertSame(options, result.getData());
        }

        @Test
        @DisplayName("输入账号时应按账号发起 Passkey 登录")
        void startPasskeyLogin_usernamePresent_shouldUseLoginAssertion() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig(null, true, false, null));

            controller.startPasskeyLogin("", "demo");

            verify(passkeyLoginService).startLoginAssertion("demo");
            verify(passkeyLoginService, never()).startAssertionUserless();
        }

    }

    private SystemConfigDTO systemConfig(String secureEntry,
                                         boolean passkeyEnable,
                                         boolean passkeyAutoLogin,
                                         List<Integer> sessionOptions) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setSecureLoginEntry(secureEntry);
        config.setPasskeyEnable(passkeyEnable);
        config.setPasskeyAutoLogin(passkeyAutoLogin);
        config.setSessionExpireOptions(sessionOptions);
        config.setSessionExpireDefault(60);
        return config;
    }

}