package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * {@link ProxyDownloadLimitResolver} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProxyDownloadLimitResolver 单元测试")
class ProxyDownloadLimitResolverTest {

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private ProxyDownloadLimitResolver proxyDownloadLimitResolver;

    @Nested
    @DisplayName("resolveByUserId")
    class ResolveByUserIdTest {

        @Test
        @DisplayName("用户未配置存储源记录时应回退存储源限速")
        void resolveByUserId_relationMissing_shouldFallbackToStorageLimit() {
            when(userStorageSourceService.getByUserIdAndStorageId(1, 10)).thenReturn(null);

            Integer result = proxyDownloadLimitResolver.resolveByUserId(1, 10, 1024);

            assertEquals(1024, result);
        }

        @Test
        @DisplayName("用户限速为 null 时应继承存储源限速")
        void resolveByUserId_userLimitNull_shouldInheritStorageLimit() {
            when(userStorageSourceService.getByUserIdAndStorageId(1, 10))
                    .thenReturn(createUserStorageSource(null));

            Integer result = proxyDownloadLimitResolver.resolveByUserId(1, 10, 2048);

            assertEquals(2048, result);
        }

        @Test
        @DisplayName("用户限速为 0 时应强制不限速")
        void resolveByUserId_userLimitZero_shouldForceUnlimited() {
            when(userStorageSourceService.getByUserIdAndStorageId(1, 10))
                    .thenReturn(createUserStorageSource(0));

            Integer result = proxyDownloadLimitResolver.resolveByUserId(1, 10, 2048);

            assertEquals(0, result);
        }

        @ParameterizedTest(name = "user={0}, storage={1} -> {2}")
        @CsvSource({
                "512, 1024, 512",
                "5120, 1024, 5120",
                "256, 0, 256",
                "500, , 500"
        })
        @DisplayName("用户配置正数限速时应使用用户限速")
        void resolveByUserId_userPositive_shouldUseUserLimit(Integer userLimit, Integer storageLimit, Integer expected) {
            when(userStorageSourceService.getByUserIdAndStorageId(1, 10))
                    .thenReturn(createUserStorageSource(userLimit));

            Integer result = proxyDownloadLimitResolver.resolveByUserId(1, 10, storageLimit);

            assertEquals(expected, result);
        }

        @Test
        @DisplayName("存储源和用户都未配置限速时应返回不限速")
        void resolveByUserId_allUnset_shouldReturnUnlimited() {
            when(userStorageSourceService.getByUserIdAndStorageId(1, 10))
                    .thenReturn(createUserStorageSource(null));

            Integer result = proxyDownloadLimitResolver.resolveByUserId(1, 10, null);

            assertEquals(0, result);
        }

        @Test
        @DisplayName("userId 为 null 时应回退存储源限速")
        void resolveByUserId_userIdNull_shouldFallbackToStorageLimit() {
            Integer result = proxyDownloadLimitResolver.resolveByUserId(null, 10, 1024);

            assertEquals(1024, result);
        }

    }

    @Nested
    @DisplayName("hasCustomLimitConfig")
    class HasCustomLimitConfigTest {

        @Test
        @DisplayName("存在用户级代理下载限速配置时应返回 true")
        void hasCustomLimitConfig_existsCustomLimit_shouldReturnTrue() {
            when(userStorageSourceService.existsCustomProxyLimitSpeedByStorageId(10)).thenReturn(true);

            boolean result = proxyDownloadLimitResolver.hasCustomLimitConfig(10);

            assertEquals(true, result);
        }

        @Test
        @DisplayName("storageId 为空时应返回 false")
        void hasCustomLimitConfig_storageIdNull_shouldReturnFalse() {
            boolean result = proxyDownloadLimitResolver.hasCustomLimitConfig(null);

            assertEquals(false, result);
        }

    }

    private UserStorageSource createUserStorageSource(Integer proxyLimitSpeed) {
        UserStorageSource userStorageSource = new UserStorageSource();
        userStorageSource.setUserId(1);
        userStorageSource.setStorageSourceId(10);
        userStorageSource.setProxyLimitSpeed(proxyLimitSpeed);
        return userStorageSource;
    }

}