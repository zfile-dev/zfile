package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link StorageSourceConfigService} 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = StorageSourceConfigServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("StorageSourceConfigService 集成测试")
class StorageSourceConfigServiceIntegrationTest {

    private static final Integer TEST_STORAGE_ID = 99996;

    private static final Integer OTHER_STORAGE_ID = 99995;

    @Autowired
    private StorageSourceConfigService storageSourceConfigService;

    @Autowired
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        clearTestDataAndCache();
    }

    @AfterEach
    void tearDown() {
        clearTestDataAndCache();
    }

    @Nested
    @DisplayName("saveBatch")
    class SaveBatchTest {

        @Test
        @DisplayName("批量保存后应清理查询缓存")
        void saveBatch_shouldEvictQueryCache() {
            storageSourceConfigMapper.insert(createStorageSourceConfig("bucketName", "Bucket", "old-bucket"));

            List<StorageSourceConfig> cachedBefore = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedBefore.size());
            assertEquals("old-bucket", cachedBefore.get(0).getValue());

            storageSourceConfigService.saveBatch(TEST_STORAGE_ID, List.of(
                    createStorageSourceConfig("bucketName", "Bucket", "new-bucket"),
                    createStorageSourceConfig("endPoint", "接入点", "https://oss.example.com")
            ));

            List<StorageSourceConfig> cachedAfter = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(2, cachedAfter.size());
            assertEquals("new-bucket", cachedAfter.get(0).getValue());
            assertEquals("https://oss.example.com", cachedAfter.get(1).getValue());
        }

        @Test
        @DisplayName("批量保存中途插入失败时应整体回滚且查询只返回已提交数据")
        void saveBatch_insertFails_shouldRollbackAndServeCommittedData() {
            storageSourceConfigMapper.insert(createStorageSourceConfig("bucketName", "Bucket", "old-bucket"));
            StorageSourceConfig otherStorageConfig = createStorageSourceConfig("endPoint", "接入点", "other");
            otherStorageConfig.setStorageId(OTHER_STORAGE_ID);
            storageSourceConfigMapper.insert(otherStorageConfig);

            StorageSourceConfig valid = createStorageSourceConfig("bucketName", "Bucket", "new-bucket");
            StorageSourceConfig primaryKeyConflict = createStorageSourceConfig("endPoint", "接入点", "https://oss.example.com");
            primaryKeyConflict.setId(otherStorageConfig.getId());

            assertThrows(DataAccessException.class,
                    () -> storageSourceConfigService.saveBatch(TEST_STORAGE_ID, List.of(valid, primaryKeyConflict)));

            List<StorageSourceConfig> committed = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(1, committed.size());
            assertEquals("old-bucket", committed.get(0).getValue());
            assertEquals("other",
                    storageSourceConfigService.selectStorageConfigByStorageId(OTHER_STORAGE_ID).get(0).getValue());
        }

    }

    @Nested
    @DisplayName("updateBatch")
    class UpdateBatchTest {

        @Test
        @DisplayName("批量更新后应清理查询缓存")
        void updateBatch_shouldEvictQueryCache() {
            StorageSourceConfig storageSourceConfig = createStorageSourceConfig("bucketName", "Bucket", "old-bucket");
            storageSourceConfigMapper.insert(storageSourceConfig);

            List<StorageSourceConfig> cachedBefore = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedBefore.size());
            assertEquals("old-bucket", cachedBefore.get(0).getValue());

            StorageSourceConfig updatedConfig = createStorageSourceConfig("bucketName", "Bucket", "new-bucket");
            updatedConfig.setId(storageSourceConfig.getId());
            storageSourceConfigService.updateBatch(TEST_STORAGE_ID, List.of(updatedConfig));

            List<StorageSourceConfig> cachedAfter = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedAfter.size());
            assertEquals("new-bucket", cachedAfter.get(0).getValue());
        }

    }

    @Nested
    @DisplayName("saveValue")
    class SaveValueTest {

        @Test
        @DisplayName("已有参数时只更新该参数的值，并清理查询缓存")
        void saveValue_existing_updatesOnlyThatParam() {
            storageSourceConfigMapper.insert(createStorageSourceConfig("hostKey", "主机密钥", "old"));
            storageSourceConfigMapper.insert(createStorageSourceConfig("host", "域名或 IP", "10.0.0.1"));
            assertEquals(2, storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID).size());

            storageSourceConfigService.saveValue(TEST_STORAGE_ID, StorageTypeEnum.SFTP, "hostKey", "主机密钥", "new");

            List<StorageSourceConfig> after = storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID);
            assertEquals(2, after.size());
            assertEquals("new", storageSourceConfigService.findByStorageIdAndName(TEST_STORAGE_ID, "hostKey").getValue());
            assertEquals("10.0.0.1", storageSourceConfigService.findByStorageIdAndName(TEST_STORAGE_ID, "host").getValue());
        }

        @Test
        @DisplayName("没有该参数时新增，其他存储源的同名参数不受影响")
        void saveValue_absent_inserts() {
            StorageSourceConfig other = createStorageSourceConfig("hostKey", "主机密钥", "other");
            other.setStorageId(OTHER_STORAGE_ID);
            storageSourceConfigMapper.insert(other);
            assertEquals(0, storageSourceConfigService.selectStorageConfigByStorageId(TEST_STORAGE_ID).size());

            storageSourceConfigService.saveValue(TEST_STORAGE_ID, StorageTypeEnum.SFTP, "hostKey", "主机密钥", "recorded");

            StorageSourceConfig inserted = storageSourceConfigService.findByStorageIdAndName(TEST_STORAGE_ID, "hostKey");
            assertEquals("recorded", inserted.getValue());
            assertEquals("主机密钥", inserted.getTitle());
            assertEquals(StorageTypeEnum.SFTP, inserted.getType());
            assertEquals("other", storageSourceConfigService.findByStorageIdAndName(OTHER_STORAGE_ID, "hostKey").getValue());
        }

    }

    private void clearTestDataAndCache() {
        storageSourceConfigMapper.deleteByStorageId(TEST_STORAGE_ID);
        storageSourceConfigMapper.deleteByStorageId(OTHER_STORAGE_ID);
        Cache cache = cacheManager.getCache("storageSourceConfig");
        if (cache != null) {
            cache.clear();
        }
    }

    private StorageSourceConfig createStorageSourceConfig(String name, String title, String value) {
        StorageSourceConfig storageSourceConfig = new StorageSourceConfig();
        storageSourceConfig.setStorageId(TEST_STORAGE_ID);
        storageSourceConfig.setName(name);
        storageSourceConfig.setTitle(title);
        storageSourceConfig.setValue(value);
        storageSourceConfig.setType(StorageTypeEnum.LOCAL);
        return storageSourceConfig;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.storage.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            StorageSourceConfigService.class,
            StorageSourceConfigQueryService.class,
            StorageSourceConfigCommandService.class
    })
    static class TestApplication {
    }

}