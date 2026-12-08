package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * {@link ProxyUploadLimitResolver} 单元测试。用户配置与存储源默认值的合并规则见 {@link ProxyDownloadLimitResolverTest}。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProxyUploadLimitResolver 单元测试")
class ProxyUploadLimitResolverTest {

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private ProxyUploadLimitResolver proxyUploadLimitResolver;

    @ParameterizedTest(name = "userUpload={0}, storage={1} -> {2}")
    @CsvSource({
            "512, 1024, 512",
            ", 1024, 1024"
    })
    @DisplayName("按用户的代理上传限速解析，不受用户代理下载限速影响")
    void resolveByUserId_usesUserUploadLimit(Integer userUploadLimit, Integer storageLimit, Integer expected) {
        UserStorageSource userStorageSource = new UserStorageSource();
        userStorageSource.setUserId(1);
        userStorageSource.setStorageSourceId(10);
        userStorageSource.setProxyUploadLimitSpeed(userUploadLimit);
        userStorageSource.setProxyLimitSpeed(2048);
        when(userStorageSourceService.getByUserIdAndStorageId(1, 10)).thenReturn(userStorageSource);

        assertEquals(expected, proxyUploadLimitResolver.resolveByUserId(1, 10, storageLimit));
    }

}