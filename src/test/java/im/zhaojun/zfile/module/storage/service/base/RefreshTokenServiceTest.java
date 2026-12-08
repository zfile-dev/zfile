package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link RefreshTokenService} 单元测试：按需刷新令牌、记录刷新结果，以及 OAuth2 刷新令牌换取新令牌后的保存规则。
 *
 * @author zhaojun
 */
@DisplayName("RefreshTokenService 单元测试")
class RefreshTokenServiceTest {

    private static final Integer STORAGE_ID = 999_001;

    @BeforeEach
    @AfterEach
    void clearCache() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
    }

    @Test
    @DisplayName("缓存中存在未过期令牌时直接返回且不触发刷新")
    void ensureFreshTokenInfo_cachedFresh_shouldNotRefresh() {
        RefreshTokenInfoDTO dto = new RefreshTokenInfoDTO();
        dto.setAccessToken("cached-token");
        dto.setExpiredAt((int) (System.currentTimeMillis() / 1000) + 3600);
        RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID, RefreshTokenCacheBO.RefreshTokenInfo.success(dto));

        AtomicInteger refreshCount = new AtomicInteger();
        FakeRefreshTokenService service = new FakeRefreshTokenService(refreshCount, null);

        RefreshTokenCacheBO.RefreshTokenInfo result = service.ensureFreshTokenInfo(STORAGE_ID, "fake");

        assertEquals("cached-token", result.getData().getAccessToken());
        assertEquals(0, refreshCount.get());
    }

    @Test
    @DisplayName("缓存缺失时触发刷新并返回刷新后的令牌")
    void ensureFreshTokenInfo_missing_shouldRefreshAndReturn() {
        RefreshTokenInfoDTO refreshed = new RefreshTokenInfoDTO();
        refreshed.setAccessToken("new-token");
        refreshed.setExpiredAt((int) (System.currentTimeMillis() / 1000) + 3600);

        AtomicInteger refreshCount = new AtomicInteger();
        FakeRefreshTokenService service = new FakeRefreshTokenService(refreshCount, refreshed);

        RefreshTokenCacheBO.RefreshTokenInfo result = service.ensureFreshTokenInfo(STORAGE_ID, "fake");

        assertEquals("new-token", result.getData().getAccessToken());
        assertEquals(1, refreshCount.get());
    }

    @Test
    @DisplayName("刷新后缓存仍为空时抛出 SystemException")
    void ensureFreshTokenInfo_refreshLeavesNull_shouldThrow() {
        AtomicInteger refreshCount = new AtomicInteger();
        FakeRefreshTokenService service = new FakeRefreshTokenService(refreshCount, null);

        SystemException ex = assertThrows(SystemException.class,
                () -> service.ensureFreshTokenInfo(STORAGE_ID, "fake"));

        assertTrue(ex.getMessage().contains("未找到刷新令牌信息"));
        assertEquals(1, refreshCount.get());
    }

    @Nested
    @DisplayName("记录刷新结果")
    class RefreshTokenCache {

        private final FakeRefreshTokenService service = new FakeRefreshTokenService(new AtomicInteger(), null);

        @Test
        @DisplayName("刷新成功时缓存新令牌")
        void refreshTokenCache_success_cachesToken() {
            RefreshTokenInfoDTO token = RefreshTokenInfoDTO.success("new-access", "new-refresh", 3600);

            service.refreshTokenCache(STORAGE_ID, () -> token);

            RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
            assertTrue(info.isSuccess());
            assertSame(token, info.getData());
        }

        @Test
        @DisplayName("刷新失败时缓存失败提示并抛出保留原异常的 SystemException")
        void refreshTokenCache_failure_recordsStatusAndKeepsCause() {
            IllegalStateException cause = new IllegalStateException("invalid_grant");

            SystemException e = assertThrows(SystemException.class,
                    () -> service.refreshTokenCache(STORAGE_ID, () -> {
                        throw cause;
                    }));

            assertSame(cause, e.getCause());
            assertEquals("存储源 " + STORAGE_ID + " 刷新令牌失败: invalid_grant", e.getMessage());
            RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
            assertFalse(info.isSuccess());
            assertEquals("AccessToken 刷新失败: invalid_grant", info.getMsg());
        }

        @Test
        @DisplayName("刷新抛出业务异常时保留其错误码和状态码并补充存储源信息")
        void refreshTokenCache_bizFailure_keepsErrorCode() {
            BizException e = assertThrows(BizException.class,
                    () -> service.refreshTokenCache(STORAGE_ID, () -> {
                        throw new BizException(ErrorCode.BIZ_FORBIDDEN, "凭证无效");
                    }));

            assertEquals(ErrorCode.BIZ_FORBIDDEN.getCode(), e.getCode());
            assertEquals(ErrorCode.BIZ_FORBIDDEN.getHttpStatus(), e.getHttpStatus());
            assertEquals("存储源 " + STORAGE_ID + " 刷新令牌失败: 凭证无效", e.getMessage());
            assertFalse(RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).isSuccess());
        }

    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("OAuth2 刷新令牌换取新令牌")
    class RefreshOAuth2Token {

        private static final int DAY_SECONDS = 24 * 60 * 60;

        @Mock
        private StorageSourceConfigService configService;

        private final FakeRefreshTokenService service = new FakeRefreshTokenService(new AtomicInteger(), null);

        private final StorageSourceConfig refreshTokenConfig = config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh");

        private final StorageSourceConfig accessTokenConfig = config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old-access");

        private final StorageSourceConfig expiredAtConfig = config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "1");

        private final List<String> requestedRefreshTokens = new ArrayList<>();

        @BeforeEach
        void stubRefreshToken() {
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                    .thenReturn(refreshTokenConfig);
        }

        private void stubSaveTargets() {
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                    .thenReturn(accessTokenConfig);
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                    .thenReturn(expiredAtConfig);
        }

        private void refresh(Integer defaultExpiresIn, String responseJson) {
            service.refreshOAuth2Token(STORAGE_ID, configService, defaultExpiresIn, refreshToken -> {
                requestedRefreshTokens.add(refreshToken);
                return JsonUtil.parseObjectNodeRequired(responseJson);
            });
        }

        private static long nowSeconds() {
            return System.currentTimeMillis() / 1000;
        }

        @Test
        @DisplayName("用当前刷新令牌请求新令牌，保存三项令牌配置并缓存新令牌")
        void refreshOAuth2Token_fullResponse_savesAndCachesTokens() {
            stubSaveTargets();

            long before = nowSeconds();
            refresh(null, "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\",\"expires_in\":3600}");
            long after = nowSeconds();

            assertEquals(List.of("old-refresh"), requestedRefreshTokens);
            verify(configService).updateBatch(STORAGE_ID, List.of(accessTokenConfig, refreshTokenConfig, expiredAtConfig));
            assertEquals("new-access", accessTokenConfig.getValue());
            assertEquals("new-refresh", refreshTokenConfig.getValue());
            long expiredAt = Long.parseLong(expiredAtConfig.getValue());
            assertTrue(expiredAt >= before + 3600 && expiredAt <= after + 3600, expiredAtConfig.getValue());
            RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
            assertTrue(info.isSuccess());
            assertEquals("new-access", info.getData().getAccessToken());
            assertEquals("new-refresh", info.getData().getRefreshToken());
            assertEquals(expiredAt, info.getData().getExpiredAt().longValue());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"access_token\":\"new-access\",\"expires_in\":3600}",
                "{\"access_token\":\"new-access\",\"refresh_token\":null,\"expires_in\":3600}",
                "{\"access_token\":\"new-access\",\"refresh_token\":\"\",\"expires_in\":3600}"})
        @DisplayName("响应未返回新的 refresh_token 时保存并缓存当前刷新令牌")
        void refreshOAuth2Token_noNewRefreshToken_keepsCurrent(String responseJson) {
            stubSaveTargets();

            refresh(null, responseJson);

            assertEquals("old-refresh", refreshTokenConfig.getValue());
            assertEquals("old-refresh", RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData().getRefreshToken());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\"}",
                "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\",\"expires_in\":null}"})
        @DisplayName("响应未返回 expires_in 时按服务商默认有效期计算到期时间")
        void refreshOAuth2Token_noExpiresIn_usesDefault(String responseJson) {
            stubSaveTargets();

            long before = nowSeconds();
            refresh(30 * DAY_SECONDS, responseJson);
            long after = nowSeconds();

            long expiredAt = Long.parseLong(expiredAtConfig.getValue());
            assertTrue(expiredAt >= before + 30 * DAY_SECONDS && expiredAt <= after + 30 * DAY_SECONDS,
                    expiredAtConfig.getValue());
            assertEquals(expiredAt, RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData().getExpiredAt().longValue());
        }

        @Test
        @DisplayName("响应未返回 expires_in 且服务商无默认有效期时刷新失败且不写配置")
        void refreshOAuth2Token_noExpiresInWithoutDefault_failsWithoutSaving() {
            SystemException e = assertThrows(SystemException.class,
                    () -> refresh(null, "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\"}"));

            assertTrue(e.getCause().getMessage().contains("未返回 expires_in"), e.getCause().getMessage());
            assertTrue(RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getMsg().contains("未返回 expires_in"));
            assertEquals("old-refresh", refreshTokenConfig.getValue());
            verify(configService, never()).updateBatch(any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"refresh_token\":\"new-refresh\",\"expires_in\":3600}",
                "{\"access_token\":null,\"refresh_token\":\"new-refresh\",\"expires_in\":3600}",
                "{\"access_token\":\"\",\"refresh_token\":\"new-refresh\",\"expires_in\":3600}"})
        @DisplayName("响应缺少 access_token 时刷新失败且不写配置")
        void refreshOAuth2Token_noAccessToken_failsWithoutSaving(String responseJson) {
            SystemException e = assertThrows(SystemException.class, () -> refresh(3600, responseJson));

            assertTrue(e.getCause().getMessage().contains("获取到令牌为空"), e.getCause().getMessage());
            assertFalse(RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).isSuccess());
            assertEquals("old-refresh", refreshTokenConfig.getValue());
            verify(configService, never()).updateBatch(any(), any());
        }

        private static StorageSourceConfig config(String name, String value) {
            StorageSourceConfig config = new StorageSourceConfig();
            config.setName(name);
            config.setValue(value);
            return config;
        }

    }

    /**
     * 仅实现 {@code refreshAccessToken}，其余 {@link BaseFileService} 方法返回默认值，
     * 用于驱动 {@link RefreshTokenService#ensureFreshTokenInfo} 的分支。
     */
    private static class FakeRefreshTokenService implements RefreshTokenService {

        private final AtomicInteger refreshCount;

        /** 刷新时写入缓存的令牌；为 null 表示刷新不写入任何缓存。 */
        private final RefreshTokenInfoDTO refreshResult;

        FakeRefreshTokenService(AtomicInteger refreshCount, RefreshTokenInfoDTO refreshResult) {
            this.refreshCount = refreshCount;
            this.refreshResult = refreshResult;
        }

        @Override
        public void refreshAccessToken() {
            refreshCount.incrementAndGet();
            if (refreshResult != null) {
                RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID,
                        RefreshTokenCacheBO.RefreshTokenInfo.success(refreshResult));
            }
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
        public StorageTypeEnum getStorageTypeEnum() {
            return null;
        }

        @Override
        public void destroy() {
        }

    }

}