package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.ImgVerifyCodeService;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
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
 * {@link ImgCodeLoginVerifyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ImgCodeLoginVerifyService 单元测试")
class ImgCodeLoginVerifyServiceTest {

    private final SystemConfigDTO systemConfig = new SystemConfigDTO();

    @Mock
    private ImgVerifyCodeService imgVerifyCodeService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private LoginSecurityStateService loginSecurityStateService;

    @InjectMocks
    private ImgCodeLoginVerifyService service;

    private void captchaRequired(boolean required) {
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(loginSecurityStateService.getCurrentClientIp()).thenReturn("10.0.0.8");
        when(loginSecurityStateService.isImageCaptchaRequired(systemConfig, "10.0.0.8")).thenReturn(required);
    }

    private static UserLoginRequest request(String captchaUuid, String captchaCode) {
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("demo");
        request.setPassword("pwd");
        request.setCaptchaUUID(captchaUuid);
        request.setCaptchaCode(captchaCode);
        return request;
    }

    @Test
    @DisplayName("不需要图形验证码时应跳过校验")
    void verify_captchaNotRequired_shouldSkip() {
        captchaRequired(false);

        service.verify(request("captcha-uuid", "captcha-code"));

        verifyNoInteractions(imgVerifyCodeService);
    }

    @Test
    @DisplayName("需要图形验证码时应使用 captchaCode 与 captchaUUID 校验")
    void verify_captchaRequired_shouldCheckCaptchaFields() {
        captchaRequired(true);

        service.verify(request("captcha-uuid", "captcha-code"));

        verify(imgVerifyCodeService).checkAndRemoveCaptcha("captcha-uuid", "captcha-code");
    }

    @Test
    @DisplayName("需要图形验证码而请求未携带时仍按空值校验，不跳过")
    void verify_captchaRequiredWithoutCaptchaFields_shouldCheckMissingCaptcha() {
        captchaRequired(true);

        service.verify(request(null, null));

        verify(imgVerifyCodeService).checkAndRemoveCaptcha(null, null);
    }

}