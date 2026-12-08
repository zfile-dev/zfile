package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.param.RestClientParam;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link AbstractProxyTransferService#applyNetworkProxy} 注入链路单元测试。
 * <p>
 * 验证 RestClientParam 类存储源在创建 RestClient 时, 按 {@code proxyId} 经
 * {@link NetworkProxyService#resolveProxyConfig} 解析代理配置并注入到 builder。
 *
 * @author zhaojun
 */
@DisplayName("AbstractProxyTransferService 网络代理注入单元测试")
class AbstractProxyTransferServiceProxyTest {

    @Test
    @DisplayName("RestClientParam 存储源按 proxyId 解析代理并注入 builder")
    void applyNetworkProxy_restClientParam_shouldResolveByProxyIdAndInject() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        ProxyConfig resolved = ProxyConfig.of("HTTP", "127.0.0.1", 7890, "u1", "p1");
        when(networkProxyService.resolveProxyConfig(42)).thenReturn(resolved);

        RestClientParam param = new RestClientParam();
        ReflectionTestUtils.setField(param, "proxyId", 42);
        StubRestClientService service = newService(param, networkProxyService);

        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        service.applyNetworkProxy(builder);
        ProxyConfig injected = builder.build().getProxyConfig();

        verify(networkProxyService).resolveProxyConfig(42);
        assertSame(resolved, injected);
    }

    @Test
    @DisplayName("proxyId 为空仍调用解析, 注入禁用配置")
    void applyNetworkProxy_nullProxyId_shouldInjectDisabled() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
        when(networkProxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());

        RestClientParam param = new RestClientParam();
        StubRestClientService service = newService(param, networkProxyService);

        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        service.applyNetworkProxy(builder);
        ProxyConfig injected = builder.build().getProxyConfig();

        verify(networkProxyService).resolveProxyConfig(null);
        assertFalse(injected.isEnabled());
    }

    @Test
    @DisplayName("非 RestClientParam 存储源不解析代理, builder 保留默认禁用配置")
    void applyNetworkProxy_nonRestClientParam_shouldSkip() {
        NetworkProxyService networkProxyService = mock(NetworkProxyService.class);

        PlainProxyTransferParam param = new PlainProxyTransferParam();
        StubPlainService service = new StubPlainService();
        service.param = param;
        ReflectionTestUtils.setField(service, "networkProxyService", networkProxyService);

        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        service.applyNetworkProxy(builder);
        ProxyConfig injected = builder.build().getProxyConfig();

        verifyNoInteractions(networkProxyService);
        assertFalse(injected.isEnabled());
    }

    private StubRestClientService newService(RestClientParam param, NetworkProxyService networkProxyService) {
        StubRestClientService service = new StubRestClientService();
        service.param = param;
        ReflectionTestUtils.setField(service, "networkProxyService", networkProxyService);
        return service;
    }

    /**
     * 仅用于测试的 RestClientParam 类存储源 stub, 所有业务方法均为空实现。
     */
    static class StubRestClientService extends AbstractProxyTransferService<RestClientParam> {

        @Override
        public void init() { }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.ONE_DRIVE;
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public void destroy() { }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) { }

        @Override
        public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) {
            return null;
        }

    }

    /**
     * 非 RestClientParam 的传输代理参数, 用于验证 applyNetworkProxy 对其跳过。
     */
    static class PlainProxyTransferParam extends ProxyTransferParam {
    }

    /**
     * 仅用于测试的非 RestClientParam 类存储源 stub。
     */
    static class StubPlainService extends AbstractProxyTransferService<PlainProxyTransferParam> {

        @Override
        public void init() { }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public void destroy() { }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) { }

        @Override
        public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) {
            return null;
        }

    }

}