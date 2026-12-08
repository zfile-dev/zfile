package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourceLicensePolicy.Default} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceLicensePolicy 默认策略单元测试")
class StorageSourceLicensePolicyTest {

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @InjectMocks
    private StorageSourceLicensePolicy.Default policy;

    @Test
    @DisplayName("默认策略最多支持 8 个存储源，达到或超过上限时拒绝新增")
    void checkCanCreateStorageSource_enforcesEightStorageLimit() {
        when(storageSourceMapper.selectCount(null)).thenReturn(7L, 8L, 12L);

        assertEquals(StorageSourceLicensePolicy.FREE_MAX_STORAGES, policy.getMaxStorageSources());
        assertDoesNotThrow(() -> policy.checkCanCreateStorageSource());

        BizException atLimit = assertThrows(BizException.class, () -> policy.checkCanCreateStorageSource());
        assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), atLimit.getCode());

        BizException overLimit = assertThrows(BizException.class, () -> policy.checkCanCreateStorageSource());
        assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), overLimit.getCode());
    }

}