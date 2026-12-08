package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.param.S3Param;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.apache.ProxyConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link AbstractS3BaseFileService#buildProxyAwareHttpClientBuilder()} 网络出站代理注入单元测试。
 * <p>
 * 验证 S3 系存储源按 {@code proxyId} 经 {@link NetworkProxyService#resolveProxyConfig} 解析代理配置后,
 * 仅对 HTTP 类型代理注入 host/port(及凭证); SOCKS / 未启用 / 未命中均走直连(无 host)。
 * <p>
 * 被测方法对所有分支均显式构造关闭系统属性/环境变量探测的 {@link ProxyConfiguration},
 * 故可通过反射读取 ApacheHttpClient.Builder 内部的 proxyConfiguration 做稳定断言, 不受运行环境代理干扰。
 *
 * @author zhaojun
 */
@DisplayName("AbstractS3BaseFileService 网络出站代理注入单元测试")
class AbstractS3BaseFileServiceProxyTest {

    /**
     * 构造一个 param.getProxyId() 返回指定值, 且父类 networkProxyService 按该 proxyId
     * 返回指定 ProxyConfig 的 S3ServiceImpl。
     */
    private S3ServiceImpl newService(Integer proxyId, NetworkProxyService networkProxyService) {
        S3Param param = mock(S3Param.class);
        when(param.getProxyId()).thenReturn(proxyId);

        S3ServiceImpl service = new S3ServiceImpl();
        service.param = param;
        ReflectionTestUtils.setField(service, "storageId", 7);
        ReflectionTestUtils.setField(service, "networkProxyService", networkProxyService);
        return service;
    }

    /**
     * 读取 ApacheHttpClient.Builder 内部已设置的 ProxyConfiguration。
     */
    private ProxyConfiguration extractProxyConfiguration(SdkHttpClient.Builder<?> builder) {
        ProxyConfiguration proxyConfiguration =
                (ProxyConfiguration) ReflectionTestUtils.getField(builder, "proxyConfiguration");
        assertNotNull(proxyConfiguration);
        return proxyConfiguration;
    }

    @Test
    @DisplayName("HTTP 代理且有凭证: 注入 host/port 与账号密码")
    void httpProxyWithCredential_injectsProxyConfiguration() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        when(networkProxyService.resolveProxyConfig(42))
                .thenReturn(ProxyConfig.of("HTTP", "127.0.0.1", 7890, "u1", "p1"));
        S3ServiceImpl service = newService(42, networkProxyService);

        SdkHttpClient.Builder<?> builder = service.buildProxyAwareHttpClientBuilder();

        verify(networkProxyService).resolveProxyConfig(42);
        ProxyConfiguration injected = extractProxyConfiguration(builder);
        assertEquals("127.0.0.1", injected.host());
        assertEquals(7890, injected.port());
        assertEquals("u1", injected.username());
        assertEquals("p1", injected.password());
    }

    @Test
    @DisplayName("HTTP 代理无凭证: 注入 host/port 但不带账号密码")
    void httpProxyWithoutCredential_injectsWithoutAuth() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        when(networkProxyService.resolveProxyConfig(43))
                .thenReturn(ProxyConfig.of("HTTP", "10.0.0.2", 1080, null, null));
        S3ServiceImpl service = newService(43, networkProxyService);

        SdkHttpClient.Builder<?> builder = service.buildProxyAwareHttpClientBuilder();

        ProxyConfiguration injected = extractProxyConfiguration(builder);
        assertEquals("10.0.0.2", injected.host());
        assertEquals(1080, injected.port());
        assertNull(injected.username());
        assertNull(injected.password());
    }

    @Test
    @DisplayName("SOCKS 代理: 跳过注入, 走直连(无 host)")
    void socksProxy_skipsInjection() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        when(networkProxyService.resolveProxyConfig(44))
                .thenReturn(ProxyConfig.of("SOCKS", "127.0.0.1", 1080, "u", "p"));
        S3ServiceImpl service = newService(44, networkProxyService);

        SdkHttpClient.Builder<?> builder = service.buildProxyAwareHttpClientBuilder();

        verify(networkProxyService).resolveProxyConfig(44);
        assertNull(extractProxyConfiguration(builder).host());
    }

    @Test
    @DisplayName("proxyId 为空: 解析得禁用配置, 走直连(无 host)")
    void nullProxyId_skipsInjection() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        when(networkProxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
        S3ServiceImpl service = newService(null, networkProxyService);

        SdkHttpClient.Builder<?> builder = service.buildProxyAwareHttpClientBuilder();

        verify(networkProxyService).resolveProxyConfig(null);
        assertNull(extractProxyConfiguration(builder).host());
    }

}