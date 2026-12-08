package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.controller.UserController;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.util.LoginEntryPathUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.lang.reflect.Method;

/**
 * 应用就绪后将登录方法注册到动态入口；须使用容器代理对象，确保登录日志和限流切面生效。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class SecureLoginEntryInitializer {

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @Resource
    private UserController userController;

    @EventListener(ApplicationReadyEvent.class)
    public void initSecureLoginEntry() throws NoSuchMethodException {
        Method doLoginMethod = UserController.class.getMethod("doLogin", UserLoginRequest.class);
        SystemConfigDTO systemConfigDTO = systemConfigService.getSystemConfig();
        String secureLoginEntry = systemConfigDTO.getSecureLoginEntry();
        RequestMappingInfo requestMappingInfo = LoginEntryPathUtils.buildLoginRequestMappingInfo(secureLoginEntry);
        dynamicRequestMappingRegistry.register(
                SystemConfig.SECURE_LOGIN_ENTRY_NAME, requestMappingInfo, userController, doLoginMethod);
        log.info("注册安全登录入口成功，当前登录路径为: {}", LoginEntryPathUtils.resolveLoginPath(secureLoginEntry));
    }

}