package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateStorageSortRequest;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourceTransactionService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceTransactionService 单元测试")
class StorageSourceTransactionServiceTest {

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private StorageSourcePersistenceService storageSourcePersistenceService;

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private ZFileCacheManager zfileCacheManager;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private StorageSourceLicensePolicy storageSourceLicensePolicy;

    @InjectMocks
    private StorageSourceTransactionService storageSourceTransactionService;

    @Nested
    @DisplayName("updateStorageSort")
    class UpdateStorageSortTest {

        @Test
        @DisplayName("排序变更后应清理用户可用存储源缓存")
        void updateStorageSort_sortChanged_shouldClearUserEnableStorageSourceCache() {
            List<UpdateStorageSortRequest> requestList = List.of(
                    createUpdateStorageSortRequest(2, 1),
                    createUpdateStorageSortRequest(1, 0)
            );

            storageSourceTransactionService.updateStorageSort(requestList);

            verify(storageSourceMapper).updateSetOrderNumById(0, 2);
            verify(storageSourceMapper).updateSetOrderNumById(1, 1);
            verify(zfileCacheManager).clearUserEnableStorageSourceCache();
            verify(auditLogService).success(AuditLogActionEnum.STORAGE_SORT, "STORAGE", null,
                    "存储源排序", "调整存储源排序", Map.of(
                            "changedFields", List.of("storage[2].orderNum", "storage[1].orderNum"),
                            "changes", List.of(
                                    Map.of("field", "storage[2].orderNum", "oldValue", 1, "newValue", 0),
                                    Map.of("field", "storage[1].orderNum", "oldValue", 0, "newValue", 1))));
        }

        @Test
        @DisplayName("排序未变更时不清理用户可用存储源缓存")
        void updateStorageSort_sortNotChanged_shouldNotClearUserEnableStorageSourceCache() {
            List<UpdateStorageSortRequest> requestList = List.of(
                    createUpdateStorageSortRequest(1, 0),
                    createUpdateStorageSortRequest(2, 1)
            );

            storageSourceTransactionService.updateStorageSort(requestList);

            verify(storageSourceMapper, never()).updateSetOrderNumById(any(Integer.class), any(Integer.class));
            verify(zfileCacheManager, never()).clearUserEnableStorageSourceCache();
            verify(auditLogService, never()).success(any(), any(), any(), any(), any(), any());
        }

    }

    @Nested
    @DisplayName("saveStorageSourceData")
    class SaveStorageSourceDataTest {

        @Test
        @DisplayName("新增存储源时应保存参数并补齐默认权限")
        void saveStorageSourceData_newStorage_shouldSaveConfigAndAddDefaultPermissions() {
            StorageSource storageSource = createStorageSource(null, "local-test", "测试存储源");
            SaveStorageSourceRequest request = new SaveStorageSourceRequest();
            request.setStorageSourceAllParam(new StorageSourceAllParamDTO());

            StorageSource dbSaveResult = createStorageSource(1, "local-test", "测试存储源");
            List<StorageSourceConfig> storageSourceConfigList = List.of(createStorageSourceConfig(1, "endPoint", "接入点", "https://oss.example.com"));
            when(storageSourcePersistenceService.saveOrUpdate(storageSource)).thenReturn(dbSaveResult);
            when(storageSourceConfigService.storageSourceAllParamToConfigList(1, StorageTypeEnum.LOCAL, request.getStorageSourceAllParam()))
                    .thenReturn(storageSourceConfigList);

            Integer storageId = storageSourceTransactionService.saveStorageSourceData(storageSource, request, true);

            assertEquals(1, storageId);
            verify(storageSourceLicensePolicy).checkCanCreateStorageSource();
            verify(storageSourceConfigService).saveBatch(1, storageSourceConfigList);
            verify(userStorageSourceService).addDefaultPermissionsForAllUsersInStorageSource(1);
        }

        @Test
        @DisplayName("编辑已有存储源时不校验存储源数量上限")
        void saveStorageSourceData_editStorage_shouldSkipLimitCheck() {
            StorageSource storageSource = createStorageSource(9, "existing", "既有存储源");
            SaveStorageSourceRequest request = new SaveStorageSourceRequest();
            request.setStorageSourceAllParam(new StorageSourceAllParamDTO());
            when(storageSourcePersistenceService.saveOrUpdate(storageSource)).thenReturn(storageSource);
            when(storageSourceConfigService.storageSourceAllParamToConfigList(9, StorageTypeEnum.LOCAL, request.getStorageSourceAllParam()))
                    .thenReturn(List.of());

            Integer storageId = storageSourceTransactionService.saveStorageSourceData(storageSource, request, false);

            assertEquals(9, storageId);
            verify(storageSourceLicensePolicy, never()).checkCanCreateStorageSource();
        }

    }

    @Nested
    @DisplayName("copyStorageSourceData")
    class CopyStorageSourceDataTest {

        @Test
        @DisplayName("复制存储源时应发布复制事件")
        void copyStorageSourceData_shouldPublishCopyEvent() {
            StorageSource sourceStorageSource = createStorageSource(1, "source-key", "源存储源");
            CopyStorageSourceRequest request = new CopyStorageSourceRequest();
            request.setFromId(1);
            request.setToKey("target-key");
            request.setToName("目标存储源");

            StorageSource dbSaveResult = createStorageSource(2, "target-key", "目标存储源");
            when(storageSourcePersistenceService.saveOrUpdate(any(StorageSource.class))).thenReturn(dbSaveResult);

            StorageSourceService.CopyStorageSourceDataResult result =
                    storageSourceTransactionService.copyStorageSourceData(sourceStorageSource, request);

            ArgumentCaptor<StorageSource> storageSourceArgumentCaptor = ArgumentCaptor.forClass(StorageSource.class);
            verify(storageSourceLicensePolicy).checkCanCreateStorageSource();
            verify(storageSourcePersistenceService).saveOrUpdate(storageSourceArgumentCaptor.capture());
            assertNull(storageSourceArgumentCaptor.getValue().getId());
            assertEquals("target-key", storageSourceArgumentCaptor.getValue().getKey());
            assertEquals("目标存储源", storageSourceArgumentCaptor.getValue().getName());

            ArgumentCaptor<StorageSourceCopyEvent> eventCaptor = ArgumentCaptor.forClass(StorageSourceCopyEvent.class);
            verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            assertEquals(1, eventCaptor.getValue().getFromId());
            assertEquals(2, eventCaptor.getValue().getNewId());
            assertEquals(2, result.newStorageId());
        }

    }

    @Nested
    @DisplayName("deleteStorageSourceCascade")
    class DeleteStorageSourceCascadeTest {

        @Test
        @DisplayName("应在同一事务内先发布删除事件再删除存储源主行")
        void deleteStorageSourceCascade_shouldPublishDeleteEventThenDeleteStorage() {
            StorageSource storageSource = createStorageSource(1, "local-key", "本地存储");

            storageSourceTransactionService.deleteStorageSourceCascade(storageSource);

            // 事件先于主行删除发布：子表监听器在同事务内先删，主行后删，保证原子级联
            InOrder inOrder = inOrder(applicationEventPublisher, storageSourcePersistenceService);
            ArgumentCaptor<StorageSourceDeleteEvent> eventCaptor = ArgumentCaptor.forClass(StorageSourceDeleteEvent.class);
            inOrder.verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            inOrder.verify(storageSourcePersistenceService).deleteStorageSource(storageSource);
            assertEquals(1, eventCaptor.getValue().getId());
        }

    }

    private StorageSource createStorageSource(Integer id, String key, String name) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setKey(key);
        storageSource.setName(name);
        storageSource.setType(StorageTypeEnum.LOCAL);
        return storageSource;
    }

    private UpdateStorageSortRequest createUpdateStorageSortRequest(Integer id, Integer orderNum) {
        UpdateStorageSortRequest request = new UpdateStorageSortRequest();
        request.setId(id);
        request.setOrderNum(orderNum);
        return request;
    }

    private StorageSourceConfig createStorageSourceConfig(Integer storageId, String name, String title, String value) {
        StorageSourceConfig storageSourceConfig = new StorageSourceConfig();
        storageSourceConfig.setStorageId(storageId);
        storageSourceConfig.setName(name);
        storageSourceConfig.setTitle(title);
        storageSourceConfig.setValue(value);
        storageSourceConfig.setType(StorageTypeEnum.LOCAL);
        return storageSourceConfig;
    }

}