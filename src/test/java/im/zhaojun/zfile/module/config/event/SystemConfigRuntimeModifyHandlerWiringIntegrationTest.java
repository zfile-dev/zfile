package im.zhaojun.zfile.module.config.event;

import org.springframework.test.context.ActiveProfiles;
import im.zhaojun.zfile.core.config.security.SaTokenDaoDatabaseJackson;
import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.link.service.DirectLinkPrefixModifyHandler;
import im.zhaojun.zfile.module.user.service.SecureLoginEntryModifyHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * 运行时副作用处理器跨模块装配集成测试。
 * <p>
 * 处理器实现分散在 link / user 模块，通过 config 模块的
 * {@link ISystemConfigRuntimeModifyHandler} SPI 被
 * {@link SystemConfigRuntimeModifyHandlerChain} 收集。
 * 本测试用与主应用一致的包扫描方式验证跨模块 Bean 发现与处理器链路由正确。
 *
 * @author zhaojun
 */
@ActiveProfiles("test")
@SpringBootTest(
        classes = SystemConfigRuntimeModifyHandlerWiringIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("运行时副作用处理器跨模块装配测试")
class SystemConfigRuntimeModifyHandlerWiringIntegrationTest {

    @Autowired
    private SystemConfigRuntimeModifyHandlerChain handlerChain;

    @Autowired
    private List<ISystemConfigRuntimeModifyHandler> handlers;

    @MockitoBean
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @MockitoBean
    private SaTokenDaoDatabaseJackson saTokenDaoDatabaseJackson;

    @Test
    @DisplayName("包扫描应发现 link / user 模块中的处理器实现")
    void scan_discoversCrossModuleHandlers() {
        assertTrue(handlers.stream().anyMatch(h -> h instanceof DirectLinkPrefixModifyHandler),
                "应发现 link 模块的 DirectLinkPrefixModifyHandler");
        assertTrue(handlers.stream().anyMatch(h -> h instanceof SecureLoginEntryModifyHandler),
                "应发现 user 模块的 SecureLoginEntryModifyHandler");
    }

    @Test
    @DisplayName("直链前缀变更应路由到 link 模块处理器")
    void execute_directLinkPrefixChange_routedToLinkHandler() {
        SystemConfigChange change = new SystemConfigChange(
                createSystemConfig(SystemConfig.DIRECT_LINK_PREFIX_NAME, "old-prefix"),
                createSystemConfig(SystemConfig.DIRECT_LINK_PREFIX_NAME, "new-prefix"));

        handlerChain.execute(List.of(change));

        verify(dynamicRequestMappingRegistry).update(
                eq(SystemConfig.DIRECT_LINK_PREFIX_NAME), any(RequestMappingInfo.class));
    }

    @Test
    @DisplayName("安全登录入口变更应路由到 user 模块处理器并更新动态映射")
    void execute_secureLoginEntryChange_routedToUserHandler() {
        SystemConfigChange change = new SystemConfigChange(
                createSystemConfig(SystemConfig.SECURE_LOGIN_ENTRY_NAME, "old-entry"),
                createSystemConfig(SystemConfig.SECURE_LOGIN_ENTRY_NAME, "new-entry"));

        handlerChain.execute(List.of(change));

        ArgumentCaptor<RequestMappingInfo> captor = ArgumentCaptor.forClass(RequestMappingInfo.class);
        verify(dynamicRequestMappingRegistry).update(eq(SystemConfig.SECURE_LOGIN_ENTRY_NAME), captor.capture());
        assertTrue(captor.getValue().getPatternValues().contains("/user/login/new-entry"));
    }

    private SystemConfig createSystemConfig(String name, String value) {
        SystemConfig systemConfig = new SystemConfig();
        systemConfig.setName(name);
        systemConfig.setValue(value);
        return systemConfig;
    }

    @SpringBootConfiguration
    @Import(SystemConfigRuntimeModifyHandlerChain.class)
    @ComponentScan(
            basePackages = {
                    "im.zhaojun.zfile.module.config.event",
                    "im.zhaojun.zfile.module.link.service",
                    "im.zhaojun.zfile.module.user.service"
            },
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(
                    type = FilterType.ASSIGNABLE_TYPE,
                    classes = ISystemConfigRuntimeModifyHandler.class),
            // 测试类路径与主类路径同包，排除其他测试类内部的 SPI 实现（如集成测试探针）
            excludeFilters = @ComponentScan.Filter(
                    type = FilterType.REGEX,
                    pattern = ".*Test.*"))
    static class TestApplication {
    }

}