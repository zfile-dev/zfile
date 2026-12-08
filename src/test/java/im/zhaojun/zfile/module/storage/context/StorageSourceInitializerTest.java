package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourceInitializer} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceInitializer 单元测试")
class StorageSourceInitializerTest {

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Mock
    private ApplicationContext applicationContext;

    @InjectMocks
    private StorageSourceInitializer initializer;

    @AfterEach
    void tearDown() throws Exception {
        StorageSourceContext.load(Map.of());
        StorageSourceContextTestSupport.clear();
        InitializationInfoBO.removeInitializationInfo(1);
        InitializationInfoBO.removeInitializationInfo(2);
    }

    @Nested
    @DisplayName("setApplicationContext")
    class SetApplicationContextTest {

        @Test
        @DisplayName("存储源类型 Bean 读取失败时异常上抛且不初始化任何存储源")
        void setApplicationContext_loadFailed_shouldPropagate() {
            BeanCreationException failure = new BeanCreationException("localService", "init failed");
            when(applicationContext.getBeansOfType(im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService.class))
                    .thenThrow(failure);

            BeansException exception = assertThrows(BeansException.class,
                    () -> initializer.setApplicationContext(applicationContext));

            assertSame(failure, exception);
            verifyNoInteractions(storageSourceService, storageSourceConfigService);
        }

        @Test
        @DisplayName("停用存储源应跳过配置读取和初始化状态缓存")
        void setApplicationContext_disabledStorage_shouldSkipInit() {
            StorageSource disabled = createStorageSource(1, false);
            when(applicationContext.getBeansOfType(im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService.class))
                    .thenReturn(Map.of());
            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of(disabled));

            initializer.setApplicationContext(applicationContext);

            verify(storageSourceConfigService, never()).selectStorageConfigByStorageId(1);
            assertNull(InitializationInfoBO.getInitializationInfo(1));
        }

        @Test
        @DisplayName("启用存储源初始化失败时应缓存失败状态并继续处理后续存储源")
        void setApplicationContext_initFailed_shouldCacheFailure() {
            StorageSource enabled = createStorageSource(1, true);
            StorageSource disabled = createStorageSource(2, false);
            when(applicationContext.getBeansOfType(im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService.class))
                    .thenReturn(Map.of());
            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of(enabled, disabled));
            when(storageSourceConfigService.selectStorageConfigByStorageId(1)).thenReturn(List.of());

            initializer.setApplicationContext(applicationContext);

            InitializationInfoBO info = InitializationInfoBO.getInitializationInfo(1);
            assertFalse(info.isSuccess());
            assertEquals("无效或初始化失败的存储源", info.getMsg());
            verify(storageSourceConfigService).selectStorageConfigByStorageId(1);
            verify(storageSourceConfigService, never()).selectStorageConfigByStorageId(2);
        }

    }

    private StorageSource createStorageSource(Integer id, boolean enable) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setName("测试存储源" + id);
        storageSource.setKey("local" + id);
        storageSource.setType(StorageTypeEnum.LOCAL);
        storageSource.setEnable(enable);
        return storageSource;
    }

}