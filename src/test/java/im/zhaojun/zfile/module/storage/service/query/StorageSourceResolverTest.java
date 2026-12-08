package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceResolver")
class StorageSourceResolverTest {

    private static final String STORAGE_KEY = "resolver-test";

    private static final Integer STORAGE_ID = 7001;

    @Mock
    private StorageSourceService storageSourceService;

    @InjectMocks
    private StorageSourceResolver storageSourceResolver;

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.unregister(STORAGE_KEY, STORAGE_ID);
    }

    @Nested
    @DisplayName("getSavedByStorageId")
    class GetSavedByStorageIdTest {

        @Test
        @DisplayName("运行时上下文中存在服务时返回该服务")
        void getSavedByStorageId_initializedStorage_returnsService() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            StorageSourceContextTestSupport.register(STORAGE_KEY, STORAGE_ID, fileService);

            assertSame(fileService, storageSourceResolver.getSavedByStorageId(STORAGE_ID));
        }

        @Test
        @DisplayName("存储源记录不存在时抛出存储源不存在")
        void getSavedByStorageId_missingRecord_throwsStorageNotFound() {
            when(storageSourceService.findById(STORAGE_ID)).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceResolver.getSavedByStorageId(STORAGE_ID));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("存储源记录存在但未完成初始化时保留无效存储源异常")
        void getSavedByStorageId_uninitializedRecord_throwsInvalidStorageSource() {
            when(storageSourceService.findById(STORAGE_ID)).thenReturn(new StorageSource());

            InvalidStorageSourceBizException exception = assertThrows(InvalidStorageSourceBizException.class,
                    () -> storageSourceResolver.getSavedByStorageId(STORAGE_ID));

            assertEquals(STORAGE_ID, exception.getStorageId());
        }

    }

}