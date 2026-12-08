package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.result.ProxyTestResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link StorageProxyTestService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("StorageProxyTestService 单元测试")
class StorageProxyTestServiceTest {

    private final StorageProxyTestService service = new StorageProxyTestService();

    @Nested
    @DisplayName("目标地址校验")
    class TargetUrlValidationTest {

        @Test
        @DisplayName("目标地址不完整时返回失败并保留实际输入")
        void testProxy_incompleteTargetUrl_shouldReturnFailureWithTargetUrl() {
            ProxyTestResult result = service.testProxy(ProxyConfig.disabled(), "example.com/ping", 5, 10);

            assertFalse(result.isSuccess());
            assertEquals("目标地址需为完整 URL(含 http:// 或 https://)", result.getMessage());
            assertEquals("example.com/ping", result.getTargetUrl());
        }

    }

}