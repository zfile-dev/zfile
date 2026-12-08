package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import im.zhaojun.zfile.module.storage.model.request.admin.NetworkProxyCheckRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateNetworkProxyTestConfigRequest;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyResult;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyTestConfigResult;
import im.zhaojun.zfile.module.storage.model.result.ProxyTestResult;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

/**
 * {@link NetworkProxyService} 门面服务单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("NetworkProxyService 门面服务单元测试")
class NetworkProxyServiceTest {

    @Mock
    private NetworkProxyQueryService networkProxyQueryService;

    @Mock
    private NetworkProxyCommandService networkProxyCommandService;

    @Mock
    private StorageProxyTestService storageProxyTestService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @InjectMocks
    private NetworkProxyService networkProxyService;

    private NetworkProxy buildProxy() {
        NetworkProxy proxy = new NetworkProxy();
        proxy.setId(1);
        proxy.setName("香港节点");
        proxy.setType("HTTP");
        proxy.setHost("127.0.0.1");
        proxy.setPort(7890);
        proxy.setUsername("u1");
        proxy.setPassword("secret-pwd");
        proxy.setRemark("备注");
        return proxy;
    }

    @Nested
    @DisplayName("list 列表查询")
    class ListTest {

        @Test
        @DisplayName("有密码时返回密码明文")
        void list_withPassword_shouldReturnPassword() {
            when(networkProxyQueryService.listAll()).thenReturn(List.of(buildProxy()));

            List<NetworkProxyResult> results = networkProxyService.list();

            assertEquals(1, results.size());
            NetworkProxyResult result = results.get(0);
            assertEquals("香港节点", result.getName());
            assertEquals("HTTP", result.getType());
            assertEquals("127.0.0.1", result.getHost());
            assertEquals(7890, result.getPort());
            assertEquals("u1", result.getUsername());
            assertEquals("secret-pwd", result.getPassword());
        }

        @Test
        @DisplayName("无密码时 password 为空")
        void list_withoutPassword_shouldReturnNullPassword() {
            NetworkProxy proxy = buildProxy();
            proxy.setPassword(null);
            when(networkProxyQueryService.listAll()).thenReturn(List.of(proxy));

            List<NetworkProxyResult> results = networkProxyService.list();

            assertNull(results.get(0).getPassword());
        }

        @Test
        @DisplayName("未被存储源引用时关联存储源列表为空")
        void list_withoutReferencedStorageSources_shouldReturnEmptyStorageList() {
            when(networkProxyQueryService.listAll()).thenReturn(List.of(buildProxy()));
            when(storageSourceConfigMapper.selectList(org.mockito.ArgumentMatchers.any()))
                    .thenReturn(List.of());

            List<NetworkProxyResult> results = networkProxyService.list();

            assertEquals(1, results.size());
            NetworkProxyResult result = results.get(0);
            assertTrue(result.getStorageList().isEmpty());
        }

    }

    @Nested
    @DisplayName("check 监控检查")
    class CheckTest {

        @Test
        @DisplayName("按 proxyId 检查应读取库中代理参数并使用持久化探测地址")
        void check_byProxyId_shouldUseStoredParamsAndPersistedUrl() {
            when(networkProxyQueryService.findById(1)).thenReturn(buildProxy());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setProxyTestTargetUrl("https://example.com/health");
            systemConfigDTO.setProxyTestConnectTimeoutSecond(3);
            systemConfigDTO.setProxyTestReadTimeoutSecond(7);
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);
            when(storageProxyTestService.testProxy(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyInt()))
                    .thenAnswer(invocation -> ProxyTestResult.ok(204, 88, invocation.getArgument(1)));

            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setProxyId(1);

            ProxyTestResult result = networkProxyService.check(request);

            ArgumentCaptor<ProxyConfig> captor = ArgumentCaptor.forClass(ProxyConfig.class);
            org.mockito.Mockito.verify(storageProxyTestService).testProxy(captor.capture(),
                    org.mockito.ArgumentMatchers.eq("https://example.com/health"),
                    org.mockito.ArgumentMatchers.eq(3), org.mockito.ArgumentMatchers.eq(7));
            ProxyConfig passed = captor.getValue();
            assertEquals(ProxyType.HTTP, passed.getType());
            assertEquals("127.0.0.1", passed.getHost());
            assertEquals(7890, passed.getPort());
            assertEquals("secret-pwd", passed.getPassword());

            assertTrue(result.isSuccess());
            assertEquals(204, result.getHttpStatus());
            assertEquals(88, result.getCostMs());
            assertEquals("https://example.com/health", result.getTargetUrl());
        }

        @Test
        @DisplayName("按直接参数检查应使用请求参数与自定义 targetUrl")
        void check_byDirectParams_shouldUseRequestParams() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setProxyTestTargetUrl("https://example.com/default");
            config.setProxyTestConnectTimeoutSecond(5);
            config.setProxyTestReadTimeoutSecond(10);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(storageProxyTestService.testProxy(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyInt()))
                    .thenAnswer(invocation -> ProxyTestResult.fail("无法连接", 50, invocation.getArgument(1)));

            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setType("SOCKS");
            request.setHost("10.0.0.1");
            request.setPort(1080);
            request.setTargetUrl("https://example.com/ping");
            request.setConnectTimeoutSecond(2);
            request.setReadTimeoutSecond(6);

            ProxyTestResult result = networkProxyService.check(request);

            ArgumentCaptor<ProxyConfig> captor = ArgumentCaptor.forClass(ProxyConfig.class);
            org.mockito.Mockito.verify(storageProxyTestService).testProxy(captor.capture(),
                    org.mockito.ArgumentMatchers.eq("https://example.com/ping"),
                    org.mockito.ArgumentMatchers.eq(2), org.mockito.ArgumentMatchers.eq(6));
            ProxyConfig passed = captor.getValue();
            assertEquals(ProxyType.SOCKS, passed.getType());
            assertEquals("10.0.0.1", passed.getHost());
            assertEquals(1080, passed.getPort());

            assertFalse(result.isSuccess());
            assertEquals("https://example.com/ping", result.getTargetUrl());
        }

        @Test
        @DisplayName("proxyId 指向不存在的代理应抛 BIZ_NETWORK_PROXY_NOT_FOUND")
        void check_proxyIdNotFound_shouldThrow() {
            when(networkProxyQueryService.findById(99)).thenReturn(null);

            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setProxyId(99);

            BizException ex = assertThrows(BizException.class, () -> networkProxyService.check(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("编辑测试: 改了密码时应使用表单新密码, 不回捞库中密码")
        void check_editWithNewPassword_shouldUseFormPassword() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setProxyTestTargetUrl("https://example.com/default");
            config.setProxyTestConnectTimeoutSecond(5);
            config.setProxyTestReadTimeoutSecond(10);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(storageProxyTestService.testProxy(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(ProxyTestResult.ok(204, 20, "https://example.com/default"));

            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setProxyId(1);
            request.setType("HTTP");
            request.setHost("10.10.10.10");
            request.setPort(8080);
            request.setPassword("new-pwd");

            networkProxyService.check(request);

            ArgumentCaptor<ProxyConfig> captor = ArgumentCaptor.forClass(ProxyConfig.class);
            org.mockito.Mockito.verify(storageProxyTestService).testProxy(captor.capture(),
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyInt());
            assertEquals("new-pwd", captor.getValue().getPassword());
            org.mockito.Mockito.verify(networkProxyQueryService, org.mockito.Mockito.never())
                    .findById(org.mockito.ArgumentMatchers.anyInt());
        }

        @ParameterizedTest
        @CsvSource({"NONE,8080", ",8080", "HTTPS,8080", "HTTP,0"})
        @DisplayName("表单测试的协议或端口无效时报告参数无效，不发起直连探测")
        void check_formWithInvalidTypeOrPort_shouldRejectWithoutProbing(String type, Integer port) {
            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setType(type);
            request.setHost("10.0.0.1");
            request.setPort(port);

            BizException ex = assertThrows(BizException.class, () -> networkProxyService.check(request));

            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
            org.mockito.Mockito.verifyNoInteractions(storageProxyTestService);
        }

        @Test
        @DisplayName("既无主机也无 proxyId 应抛参数异常")
        void check_noHostNoProxyId_shouldThrow() {
            NetworkProxyCheckRequest request = new NetworkProxyCheckRequest();
            request.setType("HTTP");

            BizException ex = assertThrows(BizException.class, () -> networkProxyService.check(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

    }

    @Nested
    @DisplayName("代理测试配置")
    class TestConfigTest {

        @Test
        @DisplayName("更新为空配置时保存默认值")
        void updateTestConfig_blankValues_shouldSaveDefaults() {
            UpdateNetworkProxyTestConfigRequest request = new UpdateNetworkProxyTestConfigRequest();
            request.setTargetUrl(" ");

            NetworkProxyTestConfigResult result = networkProxyService.updateTestConfig(request);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals(NetworkProxyService.DEFAULT_PROBE_URL, captor.getValue().getProxyTestTargetUrl());
            assertEquals(5, captor.getValue().getProxyTestConnectTimeoutSecond());
            assertEquals(10, captor.getValue().getProxyTestReadTimeoutSecond());
            assertEquals(NetworkProxyService.DEFAULT_PROBE_URL, result.getTargetUrl());
        }

        @Test
        @DisplayName("更新为非 HTTP 地址时抛参数异常")
        void updateTestConfig_invalidUrl_shouldThrow() {
            UpdateNetworkProxyTestConfigRequest request = new UpdateNetworkProxyTestConfigRequest();
            request.setTargetUrl("ftp://example.com/ping");

            BizException ex = assertThrows(BizException.class,
                    () -> networkProxyService.updateTestConfig(request));

            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("更新超出范围的超时时间时抛参数异常")
        void updateTestConfig_timeoutOutOfRange_shouldThrow() {
            UpdateNetworkProxyTestConfigRequest request = new UpdateNetworkProxyTestConfigRequest();
            request.setTargetUrl("https://example.com/ping");
            request.setConnectTimeoutSecond(16);

            BizException ex = assertThrows(BizException.class,
                    () -> networkProxyService.updateTestConfig(request));

            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

    }

    @Nested
    @DisplayName("resolveProxyConfig 解析代理配置")
    class ResolveProxyConfigTest {

        @Test
        @DisplayName("proxyId 为空返回禁用配置, 不查询代理")
        void resolve_nullId_shouldReturnDisabled() {
            ProxyConfig config = networkProxyService.resolveProxyConfig(null);

            assertFalse(config.isEnabled());
            assertEquals(ProxyType.NONE, config.getType());
            org.mockito.Mockito.verify(networkProxyQueryService, org.mockito.Mockito.never())
                    .findById(org.mockito.ArgumentMatchers.anyInt());
        }

        @Test
        @DisplayName("已保存代理的协议无法识别时报告代理参数无效")
        void resolve_invalidType_shouldReject() {
            NetworkProxy proxy = new NetworkProxy();
            proxy.setId(2);
            proxy.setType("WEIRD");
            proxy.setHost("127.0.0.1");
            proxy.setPort(7890);
            when(networkProxyQueryService.findById(2)).thenReturn(proxy);

            BizException ex = assertThrows(BizException.class, () -> networkProxyService.resolveProxyConfig(2));

            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

    }

}