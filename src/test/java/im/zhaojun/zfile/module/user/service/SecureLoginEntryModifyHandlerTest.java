package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

/**
 * {@link SecureLoginEntryModifyHandler} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecureLoginEntryModifyHandler 单元测试")
class SecureLoginEntryModifyHandlerTest {

    @Mock
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @InjectMocks
    private SecureLoginEntryModifyHandler secureLoginEntryModifyHandler;

    @Nested
    @DisplayName("modify")
    class ModifyTest {

        @Test
        @DisplayName("安全登录入口变更后应更新动态映射")
        void modify_shouldUpdateSecureLoginEntry() {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("old-entry"),
                    createSystemConfig("new-entry"));

            secureLoginEntryModifyHandler.modify(systemConfigChange);

            ArgumentCaptor<RequestMappingInfo> captor = ArgumentCaptor.forClass(RequestMappingInfo.class);
            verify(dynamicRequestMappingRegistry).update(eq(SystemConfig.SECURE_LOGIN_ENTRY_NAME), captor.capture());
            assertTrue(captor.getValue().getPatternValues().contains("/user/login/new-entry"));
        }

    }

    private SystemConfig createSystemConfig(String value) {
        SystemConfig systemConfig = new SystemConfig();
        systemConfig.setName(SystemConfig.SECURE_LOGIN_ENTRY_NAME);
        systemConfig.setValue(value);
        systemConfig.setTitle("安全登录入口");
        return systemConfig;
    }

}