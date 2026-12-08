package im.zhaojun.zfile.module.user.controller;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.user.model.request.VerifyLoginTwoFactorAuthenticatorRequest;
import im.zhaojun.zfile.module.user.model.result.LoginTwoFactorAuthenticatorResult;
import im.zhaojun.zfile.module.user.service.User2FAService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserTwoFAController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserTwoFAController 控制器测试")
class UserTwoFAControllerTest {

    @Mock
    private User2FAService user2FAService;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private UserTwoFAController controller;

    @BeforeEach
    void setUp() {
        OnlyOfficeCallbackContext.set(20, "/users/demo/");
    }

    @AfterEach
    void tearDown() {
        OnlyOfficeCallbackContext.clear();
    }

    @Nested
    @DisplayName("currentUser")
    class CurrentUserTest {

        @Test
        @DisplayName("生成配置应使用当前用户 ID")
        void setupDevice_shouldUseCurrentUserId() {
            LoginTwoFactorAuthenticatorResult setup = new LoginTwoFactorAuthenticatorResult("qr", "secret");
            when(user2FAService.setupDevice(20)).thenReturn(setup);

            AjaxJson<LoginTwoFactorAuthenticatorResult> result = controller.setupDevice();

            assertSame(setup, result.getData());
        }

        @Test
        @DisplayName("验证绑定应传递当前用户、密钥和验证码")
        void deviceVerify_shouldPassCurrentUserAndCode() {
            VerifyLoginTwoFactorAuthenticatorRequest request =
                    new VerifyLoginTwoFactorAuthenticatorRequest("secret", "123456");

            AjaxJson<Void> result = controller.deviceVerify(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            verify(user2FAService).deviceVerify(20, "secret", "123456");
        }

        @Test
        @DisplayName("切换和删除 2FA 应使用当前用户 ID")
        void toggleAndDelete_shouldUseCurrentUserId() {
            assertEquals(AjaxJson.CODE_SUCCESS, controller.toggle(false).getCode());
            assertEquals(AjaxJson.CODE_SUCCESS, controller.delete().getCode());

            verify(user2FAService).toggleEnabled(20, false);
            verify(user2FAService).disable(20);
        }

    }

    @Nested
    @DisplayName("status")
    class StatusTest {

        @Test
        @DisplayName("查询当前用户的 2FA 状态")
        void status_shouldUseCurrentUserId() {
            controller.status();

            verify(user2FAService).getStatus(20);
        }

    }

    @Nested
    @DisplayName("systemEnabled")
    class SystemEnabledTest {

        @ParameterizedTest(name = "[{index}] {0} -> {1}")
        @CsvSource(value = {"NIL, false", "false, false", "true, true"}, nullValues = "NIL")
        @DisplayName("系统 2FA 开关仅在明确开启时返回 true")
        void systemEnabled_onlyExplicitTrue(Boolean twoFactorEnable, boolean expected) {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setTwoFactorEnable(twoFactorEnable);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            AjaxJson<Boolean> result = controller.systemEnabled();

            assertEquals(expected, result.getData());
        }

    }

}