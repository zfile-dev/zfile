package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * {@link SystemConfigRuntimeModifyHandlerChain} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SystemConfigRuntimeModifyHandlerChain 单元测试")
class SystemConfigRuntimeModifyHandlerChainTest {

    @Mock
    private ISystemConfigRuntimeModifyHandler matchedHandler;

    @Mock
    private ISystemConfigRuntimeModifyHandler unmatchedHandler;

    @Nested
    @DisplayName("execute")
    class ExecuteTest {

        @Test
        @DisplayName("只应调用命中的处理器")
        void execute_shouldOnlyInvokeMatchedHandlers() throws Exception {
            SystemConfigChange systemConfigChange = createChange("siteName", "旧站点名", "新站点名");
            SystemConfigRuntimeModifyHandlerChain handlerChain = createHandlerChain(List.of(matchedHandler, unmatchedHandler));

            when(matchedHandler.matches("siteName")).thenReturn(true);
            when(unmatchedHandler.matches("siteName")).thenReturn(false);

            handlerChain.execute(List.of(systemConfigChange));

            verify(matchedHandler).modify(systemConfigChange);
            verify(unmatchedHandler, never()).modify(any());
        }

        @Test
        @DisplayName("多条变更应逐条分发给对应处理器")
        void execute_multiChanges_shouldDispatchEachChange() throws Exception {
            SystemConfigChange siteNameChange = createChange("siteName", "旧站点名", "新站点名");
            SystemConfigChange secureLoginEntryChange = createChange("secureLoginEntry", "old-entry", "new-entry");
            SystemConfigRuntimeModifyHandlerChain handlerChain = createHandlerChain(List.of(matchedHandler, unmatchedHandler));

            when(matchedHandler.matches("siteName")).thenReturn(true);
            when(matchedHandler.matches("secureLoginEntry")).thenReturn(false);
            when(unmatchedHandler.matches("siteName")).thenReturn(false);
            when(unmatchedHandler.matches("secureLoginEntry")).thenReturn(true);

            handlerChain.execute(List.of(siteNameChange, secureLoginEntryChange));

            verify(matchedHandler).modify(siteNameChange);
            verify(unmatchedHandler).modify(secureLoginEntryChange);
        }

    }

    private SystemConfigRuntimeModifyHandlerChain createHandlerChain(List<ISystemConfigRuntimeModifyHandler> handlers) {
        return new SystemConfigRuntimeModifyHandlerChain(handlers);
    }

    private SystemConfigChange createChange(String name, String oldValue, String newValue) {
        return new SystemConfigChange(createSystemConfig(name, oldValue), createSystemConfig(name, newValue));
    }

    private SystemConfig createSystemConfig(String name, String value) {
        SystemConfig systemConfig = new SystemConfig();
        systemConfig.setName(name);
        systemConfig.setValue(value);
        systemConfig.setTitle(name);
        return systemConfig;
    }

}