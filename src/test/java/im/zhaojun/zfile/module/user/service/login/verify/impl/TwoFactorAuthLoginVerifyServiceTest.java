package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.service.User2FAService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link TwoFactorAuthLoginVerifyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TwoFactorAuthLoginVerifyService 单元测试")
class TwoFactorAuthLoginVerifyServiceTest {

    private final SystemConfigDTO systemConfig = new SystemConfigDTO();

    @Mock
    private User2FAService user2FAService;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private TwoFactorAuthLoginVerifyService service;

    @Test
    @DisplayName("系统未启用 2FA 时应跳过")
    void verify_systemDisabled_shouldSkip() {
        systemConfig.setTwoFactorEnable(false);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);

        service.verify(10, "two-factor-code");

        verifyNoInteractions(user2FAService);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @NullSource
    @ValueSource(strings = "two-factor-code")
    @DisplayName("用户启用 2FA 时按提交的验证码校验，未提交时以空值校验而不跳过")
    void verify_userEnabled_shouldCheckSubmittedCode(String twoFactorCode) {
        systemConfig.setTwoFactorEnable(true);
        User2FA user2FA = new User2FA();
        user2FA.setEnabled(true);
        user2FA.setSecret("secret");
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(user2FAService.getByUserId(10)).thenReturn(user2FA);

        service.verify(10, twoFactorCode);

        verify(user2FAService).checkCode("secret", twoFactorCode);
    }

}