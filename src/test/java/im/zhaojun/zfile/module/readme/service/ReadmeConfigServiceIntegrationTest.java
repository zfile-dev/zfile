package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ReadmeConfigService} 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = ReadmeConfigServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("ReadmeConfigService 集成测试")
class ReadmeConfigServiceIntegrationTest {

    private static final Integer TEST_STORAGE_ID = 99997;

    @Autowired
    private ReadmeConfigService readmeConfigService;

    @Autowired
    private ReadmeConfigMapper readmeConfigMapper;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        clearTestDataAndCache();
    }

    @AfterEach
    void tearDown() {
        clearTestDataAndCache();
    }

    @Nested
    @DisplayName("batchSave")
    class BatchSaveTest {

        @Test
        @DisplayName("批量保存后应按前端规则顺序查询")
        void batchSave_shouldPreserveRuleOrder() {
            readmeConfigService.batchSave(TEST_STORAGE_ID, List.of(
                    createReadmeConfig("/private/**", "private-readme"),
                    createReadmeConfig("/docs/**", "docs-readme"),
                    createReadmeConfig("/**", "default-readme")
            ));

            List<ReadmeConfig> result = readmeConfigService.findByStorageId(TEST_STORAGE_ID);

            assertEquals(List.of("/private/**", "/docs/**", "/**"),
                    result.stream().map(ReadmeConfig::getExpression).toList());
        }

        @Test
        @DisplayName("批量保存后应清理查询缓存")
        void batchSave_shouldEvictQueryCache() {
            readmeConfigMapper.insert(createReadmeConfig("/old/**", "old-readme"));

            List<ReadmeConfig> cachedBefore = readmeConfigService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedBefore.size());
            assertEquals("/old/**", cachedBefore.get(0).getExpression());

            readmeConfigService.batchSave(TEST_STORAGE_ID, List.of(
                    createReadmeConfig("/new/**", "new-readme")
            ));

            List<ReadmeConfig> cachedAfter = readmeConfigService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedAfter.size());
            assertEquals("/new/**", cachedAfter.get(0).getExpression());
            assertEquals("new-readme", cachedAfter.get(0).getReadmeText());
        }

        @Test
        @DisplayName("批量保存生效时间区间后应正确回显(覆盖 V110 迁移新列)")
        void batchSave_withEffectiveTimeRange_shouldPersist() {
            ReadmeConfig config = createReadmeConfig("/notice/**", "notice-text");
            Date start = new Date(1_700_000_000_000L);
            Date end = new Date(1_800_000_000_000L);
            config.setEffectiveStartTime(start);
            config.setEffectiveEndTime(end);

            readmeConfigService.batchSave(TEST_STORAGE_ID, List.of(config));

            List<ReadmeConfig> result = readmeConfigService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, result.size());
            ReadmeConfig saved = result.get(0);
            assertNotNull(saved.getEffectiveStartTime());
            assertNotNull(saved.getEffectiveEndTime());
            // 用 epoch 毫秒比较, 容差 1 秒, 规避 SQLite datetime 时区/精度差异
            assertTrue(Math.abs(start.getTime() - saved.getEffectiveStartTime().getTime()) < 1000);
            assertTrue(Math.abs(end.getTime() - saved.getEffectiveEndTime().getTime()) < 1000);
        }

    }

    private void clearTestDataAndCache() {
        readmeConfigMapper.deleteByStorageId(TEST_STORAGE_ID);
        Cache cache = cacheManager.getCache("readmeConfig");
        if (cache != null) {
            cache.clear();
        }
    }

    private ReadmeConfig createReadmeConfig(String expression, String readmeText) {
        ReadmeConfig readmeConfig = new ReadmeConfig();
        readmeConfig.setStorageId(TEST_STORAGE_ID);
        readmeConfig.setExpression(expression);
        readmeConfig.setDescription("测试目录文档");
        readmeConfig.setReadmeText(readmeText);
        readmeConfig.setDisplayMode(ReadmeDisplayModeEnum.BOTTOM);
        readmeConfig.setPathMode(ReadmePathModeEnum.RELATIVE);
        return readmeConfig;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.readme.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            ReadmeConfigService.class,
            ReadmeConfigQueryService.class,
            ReadmeConfigCommandService.class,
            StorageRuleMatchModeAssembler.class
    })
    static class TestApplication {
    }

}