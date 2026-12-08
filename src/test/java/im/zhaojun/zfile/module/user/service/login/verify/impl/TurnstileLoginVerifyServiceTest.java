package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link TurnstileLoginVerifyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TurnstileLoginVerifyService 单元测试")
class TurnstileLoginVerifyServiceTest {

    private final SystemConfigDTO systemConfig = new SystemConfigDTO();

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private LoginSecurityStateService loginSecurityStateService;

    @Mock
    private TurnstileVerifyService turnstileVerifyService;

    @InjectMocks
    private TurnstileLoginVerifyService service;

    private static UserLoginRequest request() {
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("demo");
        request.setPassword("pwd");
        request.setTurnstileToken("turnstile-token");
        return request;
    }

    @Test
    @DisplayName("未要求 Turnstile 时应跳过远程校验")
    void verify_turnstileNotRequired_shouldSkip() {
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(loginSecurityStateService.isTurnstileRequired(systemConfig)).thenReturn(false);

        service.verify(request());

        verifyNoInteractions(turnstileVerifyService);
    }

    @Test
    @DisplayName("要求 Turnstile 时应带上当前客户端 IP 校验")
    void verify_turnstileRequired_shouldVerifyWithClientIp() {
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(loginSecurityStateService.isTurnstileRequired(systemConfig)).thenReturn(true);
        when(loginSecurityStateService.getCurrentClientIp()).thenReturn("10.0.0.8");

        service.verify(request());

        verify(turnstileVerifyService).verify(systemConfig, "turnstile-token", "10.0.0.8");
    }

}