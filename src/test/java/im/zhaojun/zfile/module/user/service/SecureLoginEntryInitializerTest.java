package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.controller.UserController;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link SecureLoginEntryInitializer} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecureLoginEntryInitializer")
class SecureLoginEntryInitializerTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @Mock
    private UserController userController;

    @InjectMocks
    private SecureLoginEntryInitializer initializer;

    @Test
    @DisplayName("应使用 Spring 注入的 UserController 代理注册动态登录映射")
    void initSecureLoginEntry_shouldRegisterInjectedControllerProxy() throws Exception {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setSecureLoginEntry("secret");
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);

        initializer.initSecureLoginEntry();

        Method doLoginMethod = UserController.class.getMethod("doLogin", UserLoginRequest.class);
        ArgumentCaptor<RequestMappingInfo> captor = ArgumentCaptor.forClass(RequestMappingInfo.class);
        verify(dynamicRequestMappingRegistry).register(
                eq(SystemConfig.SECURE_LOGIN_ENTRY_NAME),
                captor.capture(),
                eq(userController),
                eq(doLoginMethod));
        assertTrue(captor.getValue().getPatternValues().contains("/user/login/secret"));
    }

}