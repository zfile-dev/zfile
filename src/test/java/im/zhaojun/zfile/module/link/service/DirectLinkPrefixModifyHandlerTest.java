package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.link.controller.DirectLinkController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * {@link DirectLinkPrefixModifyHandler} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DirectLinkPrefixModifyHandler 单元测试")
class DirectLinkPrefixModifyHandlerTest {

    @Mock
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @InjectMocks
    private DirectLinkPrefixModifyHandler directLinkPrefixModifyHandler;

    @Nested
    @DisplayName("modify")
    class ModifyTest {

        @Test
        @DisplayName("直链前缀变更后应更新动态映射")
        void modify_shouldUpdateDirectLinkPrefix() {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("old-prefix"),
                    createSystemConfig("new-prefix"));

            directLinkPrefixModifyHandler.modify(systemConfigChange);

            ArgumentCaptor<RequestMappingInfo> requestMappingInfoCaptor = ArgumentCaptor.forClass(RequestMappingInfo.class);
            verify(dynamicRequestMappingRegistry).update(
                    eq(SystemConfig.DIRECT_LINK_PREFIX_NAME),
                    requestMappingInfoCaptor.capture());

            assertTrue(requestMappingInfoCaptor.getValue().getPatternValues().stream()
                    .anyMatch(pattern -> pattern.contains("new-prefix")
                            && pattern.endsWith(DirectLinkController.DIRECT_LINK_SUFFIX_PATH)));
        }

    }

    private SystemConfig createSystemConfig(String value) {
        SystemConfig systemConfig = new SystemConfig();
        systemConfig.setName(SystemConfig.DIRECT_LINK_PREFIX_NAME);
        systemConfig.setValue(value);
        systemConfig.setTitle("直链前缀");
        return systemConfig;
    }

}