package im.zhaojun.zfile.module.storage.controller.base;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceAdminResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("存储源管理接口")
class StorageSourceControllerTest {

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private StorageSourceConvert storageSourceConvert;

    @Mock
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @InjectMocks
    private StorageSourceController controller;

    @AfterEach
    void clearRefreshTokenCache() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(3);
    }

    @Nested
    @DisplayName("storageList")
    class StorageListTest {

        @ParameterizedTest
        @CsvSource({"1024, 2048", "0, 0", ","})
        @DisplayName("存储源列表应提供上下行默认限速供用户配置参考")
        void storageList_shouldExposeStorageLimitReferences(Integer downloadLimit, Integer uploadLimit) {
            StorageSource storage = new StorageSource();
            storage.setId(3);
            StorageSourceAdminResult item = new StorageSourceAdminResult();
            item.setId(3);
            StorageSourceAllParamDTO param = new StorageSourceAllParamDTO();
            param.setProxyLimitSpeed(downloadLimit);
            param.setProxyUploadLimitSpeed(uploadLimit);
            StorageSourceDTO detail = new StorageSourceDTO();
            detail.setStorageSourceAllParam(param);

            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of(storage));
            when(storageSourceConvert.entityToAdminResultList(List.of(storage))).thenReturn(List.of(item));
            when(storageSourceService.findDTOById(3)).thenReturn(detail);
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(3)).thenReturn(true);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(3)).thenReturn(false);

            AjaxJson<List<StorageSourceAdminResult>> result = controller.storageList();

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(1, result.getData().size());
            StorageSourceAdminResult actual = result.getData().get(0);
            assertEquals(downloadLimit, actual.getStorageProxyLimitSpeed());
            assertEquals(uploadLimit, actual.getStorageProxyUploadLimitSpeed());
            assertTrue(actual.getProxyDownloadLimitConfigurable());
            assertFalse(actual.getProxyUploadLimitConfigurable());
            assertNull(actual.getRefreshTokenInfo());
        }

        @Test
        @DisplayName("存储源列表只返回令牌刷新状态，不返回令牌本身")
        void storageList_refreshTokenCached_shouldExposeStatusWithoutTokens() {
            StorageSource storage = new StorageSource();
            storage.setId(3);
            StorageSourceAdminResult item = new StorageSourceAdminResult();
            item.setId(3);
            StorageSourceDTO detail = new StorageSourceDTO();
            detail.setStorageSourceAllParam(new StorageSourceAllParamDTO());
            RefreshTokenCacheBO.putRefreshTokenInfo(3, RefreshTokenCacheBO.RefreshTokenInfo.success(
                    RefreshTokenInfoDTO.success("access-secret", "refresh-secret", 1_700_000_000)));

            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of(storage));
            when(storageSourceConvert.entityToAdminResultList(List.of(storage))).thenReturn(List.of(item));
            when(storageSourceService.findDTOById(3)).thenReturn(detail);

            StorageSourceAdminResult actual = controller.storageList().getData().get(0);

            assertTrue(actual.getRefreshTokenInfo().isSuccess());
            assertEquals(new Date(1_700_000_000_000L), actual.getRefreshTokenInfo().getExpiredAt());
            String json = JsonUtil.toJson(actual);
            assertFalse(json.contains("access-secret"));
            assertFalse(json.contains("refresh-secret"));
        }

    }

}