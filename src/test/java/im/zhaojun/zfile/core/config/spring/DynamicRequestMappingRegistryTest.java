package im.zhaojun.zfile.core.config.spring;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link DynamicRequestMappingRegistry} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("动态请求映射注册表")
class DynamicRequestMappingRegistryTest {

    @Mock
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("更新已注册的 key 时先注销旧映射，再以原处理器注册新映射")
    void update_existingKey_replacesMappingWithSameHandler() throws Exception {
        DynamicRequestMappingRegistry registry = new DynamicRequestMappingRegistry(handlerMapping);
        Object handler = new Object();
        Method method = Object.class.getDeclaredMethod("toString");
        RequestMappingInfo oldMapping = RequestMappingInfo.paths("/old").build();
        RequestMappingInfo newMapping = RequestMappingInfo.paths("/new").build();
        RequestMappingInfo latestMapping = RequestMappingInfo.paths("/latest").build();
        registry.register("login", oldMapping, handler, method);

        registry.update("login", newMapping);
        registry.update("login", latestMapping);

        InOrder inOrder = inOrder(handlerMapping);
        inOrder.verify(handlerMapping).registerMapping(oldMapping, handler, method);
        inOrder.verify(handlerMapping).unregisterMapping(oldMapping);
        inOrder.verify(handlerMapping).registerMapping(newMapping, handler, method);
        inOrder.verify(handlerMapping).unregisterMapping(newMapping);
        inOrder.verify(handlerMapping).registerMapping(latestMapping, handler, method);
    }

    @Test
    @DisplayName("更新未注册的 key 时不注册新映射")
    void update_missingKey_doesNotRegister() {
        DynamicRequestMappingRegistry registry = new DynamicRequestMappingRegistry(handlerMapping);
        RequestMappingInfo newMapping = RequestMappingInfo.paths("/new").build();

        registry.update("missing", newMapping);

        verify(handlerMapping, never()).registerMapping(eq(newMapping), any(), any());
        verify(handlerMapping, never()).unregisterMapping(any());
    }

}