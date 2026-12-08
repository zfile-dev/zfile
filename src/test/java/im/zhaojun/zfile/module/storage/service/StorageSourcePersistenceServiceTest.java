package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourcePersistenceService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourcePersistenceService 单元测试")
class StorageSourcePersistenceServiceTest {

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private ZFileCacheManager zfileCacheManager;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private Cache cache;

    @InjectMocks
    private StorageSourcePersistenceService storageSourcePersistenceService;

    @Nested
    @DisplayName("saveOrUpdate")
    class SaveOrUpdateTest {

        @Test
        @DisplayName("新增存储源别名为空时应使用自增 ID 自动生成")
        void saveOrUpdate_createWithEmptyKey_shouldUseGeneratedId() {
            StorageSource storageSource = createStorageSource(null, "", "新存储源");
            doAnswer(invocation -> {
                storageSource.setId(12);
                return 1;
            }).when(storageSourceMapper).insert(storageSource);

            StorageSource result = storageSourcePersistenceService.saveOrUpdate(storageSource);

            assertEquals("12", result.getKey());
            verify(storageSourceMapper).insert(storageSource);
            verify(storageSourceMapper).updateById(storageSource);
            verify(zfileCacheManager).clearUserEnableStorageSourceCache();
        }

        @Test
        @DisplayName("存储源别名变更时应清理旧 key 缓存")
        void saveOrUpdate_keyChanged_shouldEvictOldKeyCache() {
            StorageSource originStorageSource = createStorageSource(1, "old-key", "旧存储源");
            StorageSource storageSource = createStorageSource(1, "new-key", "新存储源");
            when(storageSourceMapper.selectById(1)).thenReturn(originStorageSource);
            when(cacheManager.getCache("storageSource")).thenReturn(cache);

            storageSourcePersistenceService.saveOrUpdate(storageSource);

            verify(cache).evict("old-key");
            verify(storageSourceMapper).updateById(storageSource);
            verify(zfileCacheManager).clearUserEnableStorageSourceCache();
        }

    }

    private StorageSource createStorageSource(Integer id, String key, String name) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setKey(key);
        storageSource.setName(name);
        return storageSource;
    }

}