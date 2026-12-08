package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FilterConfigService 集成测试
 * <p>
 * 使用真实 Spring Cache 验证查询缓存与命令侧缓存失效语义。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = FilterConfigServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("FilterConfigService 集成测试")
class FilterConfigServiceIntegrationTest {

    @Autowired
    private FilterConfigService filterConfigService;

    @Autowired
    private FilterConfigMapper filterConfigMapper;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private UserStorageSourceService userStorageSourceService;

    @MockitoBean
    private AuditLogService auditLogService;

    private static final Integer TEST_STORAGE_ID = 99999;

    @BeforeEach
    void setUp() {
        clearTestDataAndCache();
    }

    @AfterEach
    void tearDown() {
        clearTestDataAndCache();
    }

    @Nested
    @DisplayName("findByStorageId 查询测试")
    class FindByStorageIdTest {

        @Test
        @DisplayName("查询存在的存储源过滤规则")
        void findByStorageId_exist() {
            FilterConfig config1 = createFilterConfig("*.tmp", FilterConfigHiddenModeEnum.HIDDEN);
            FilterConfig config2 = createFilterConfig("*.bak", FilterConfigHiddenModeEnum.HIDDEN);
            filterConfigMapper.insert(config1);
            filterConfigMapper.insert(config2);

            List<FilterConfig> result = filterConfigService.findByStorageId(TEST_STORAGE_ID);

            assertEquals(java.util.Set.of("*.tmp", "*.bak"),
                    result.stream().map(FilterConfig::getExpression).collect(java.util.stream.Collectors.toSet()));
            assertTrue(result.stream().allMatch(config -> TEST_STORAGE_ID.equals(config.getStorageId())
                    && config.getMode() == FilterConfigHiddenModeEnum.HIDDEN));
        }

    }

    @Nested
    @DisplayName("deleteByStorageId 删除测试")
    class DeleteByStorageIdTest {

        @Test
        @DisplayName("删除存储源过滤规则")
        void deleteByStorageId_success() {
            filterConfigMapper.insert(createFilterConfig("*.tmp", FilterConfigHiddenModeEnum.HIDDEN));
            filterConfigMapper.insert(createFilterConfig("*.bak", FilterConfigHiddenModeEnum.HIDDEN));

            assertEquals(2, filterConfigMapper.findByStorageId(TEST_STORAGE_ID).size());

            int deleted = filterConfigService.deleteByStorageId(TEST_STORAGE_ID);

            assertEquals(2, deleted);
            assertTrue(filterConfigMapper.findByStorageId(TEST_STORAGE_ID).isEmpty());
        }

        @Test
        @DisplayName("删除不存在的存储源 - 返回 0")
        void deleteByStorageId_notExist() {
            int deleted = filterConfigService.deleteByStorageId(TEST_STORAGE_ID);
            assertEquals(0, deleted);
        }

    }

    @Nested
    @DisplayName("batchSave 批量保存测试")
    class BatchSaveTest {

        @ParameterizedTest
        @CsvSource({
                "FOLDER_NAME_CONTAINS, Thumbs.db, /**/*Thumbs.db*/**, '/{,**/}*Thumbs.db*/**'",
                "FILE_EXTENSION, db, /**/*.db, '/{,**/}*.db'"
        })
        @DisplayName("重新保存自动规则后应清理旧缓存并隐藏根目录及子目录文件")
        void batchSave_existingGeneratedRule_shouldHideRootAndNestedFiles(StorageRuleMatchModeEnum matchMode,
                                                                         String target,
                                                                         String expression,
                                                                         String expectedExpression) {
            FilterConfig config = createFilterConfig(expression, FilterConfigHiddenModeEnum.HIDDEN);
            config.setMatchMode(matchMode);
            config.setMatchTarget(target);
            filterConfigMapper.insert(config);
            assertFalse(filterConfigService.checkFileIsHidden(TEST_STORAGE_ID, "/Thumbs.db"));

            filterConfigService.batchSave(TEST_STORAGE_ID, filterConfigService.findByStorageId(TEST_STORAGE_ID));

            List<FilterConfig> saved = filterConfigMapper.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, saved.size());
            assertEquals(expectedExpression, saved.getFirst().getExpression());
            assertTrue(filterConfigService.checkFileIsHidden(TEST_STORAGE_ID, "/Thumbs.db"));
            assertTrue(filterConfigService.checkFileIsHidden(TEST_STORAGE_ID, "/photos/Thumbs.db"));
            assertTrue(filterConfigService.checkFileIsHidden(TEST_STORAGE_ID, "/photos/sub/Thumbs.db"));
            assertFalse(filterConfigService.checkFileIsHidden(TEST_STORAGE_ID, "/photos/photo.jpg"));
        }

        @Test
        @DisplayName("批量保存新规则")
        void batchSave_newRules() {
            List<FilterConfig> configs = Arrays.asList(
                    createFilterConfig("*.tmp", FilterConfigHiddenModeEnum.HIDDEN),
                    createFilterConfig("*.bak", FilterConfigHiddenModeEnum.HIDDEN),
                    createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.INACCESSIBLE)
            );

            filterConfigService.batchSave(TEST_STORAGE_ID, configs);

            List<FilterConfig> result = filterConfigMapper.findByStorageId(TEST_STORAGE_ID);
            assertEquals(3, result.size());
            assertEquals(List.of("*.tmp", "*.bak", "/secret/**"),
                    result.stream().map(FilterConfig::getExpression).toList());
        }

        @Test
        @DisplayName("批量保存后应清理查询缓存")
        void batchSave_shouldEvictQueryCache() {
            filterConfigMapper.insert(createFilterConfig("old_rule", FilterConfigHiddenModeEnum.HIDDEN));

            List<FilterConfig> cachedBefore = filterConfigService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedBefore.size());
            assertEquals("old_rule", cachedBefore.get(0).getExpression());

            filterConfigService.batchSave(TEST_STORAGE_ID, List.of(
                    createFilterConfig("new_rule", FilterConfigHiddenModeEnum.INACCESSIBLE)
            ));

            List<FilterConfig> cachedAfter = filterConfigService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedAfter.size());
            assertEquals("new_rule", cachedAfter.get(0).getExpression());
            assertEquals(FilterConfigHiddenModeEnum.INACCESSIBLE, cachedAfter.get(0).getMode());
        }

        @Test
        @DisplayName("批量保存生效时间区间后应正确回显(覆盖 V110 迁移新列)")
        void batchSave_withEffectiveTimeRange_shouldPersist() {
            FilterConfig config = createFilterConfig("*.log", FilterConfigHiddenModeEnum.HIDDEN);
            Date start = new Date(1_700_000_000_000L);
            Date end = new Date(1_800_000_000_000L);
            config.setEffectiveStartTime(start);
            config.setEffectiveEndTime(end);

            filterConfigService.batchSave(TEST_STORAGE_ID, List.of(config));

            List<FilterConfig> result = filterConfigMapper.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, result.size());
            FilterConfig saved = result.get(0);
            assertNotNull(saved.getEffectiveStartTime());
            assertNotNull(saved.getEffectiveEndTime());
            // 用 epoch 毫秒比较, 容差 1 秒, 规避 SQLite datetime 时区/精度差异
            assertTrue(Math.abs(start.getTime() - saved.getEffectiveStartTime().getTime()) < 1000);
            assertTrue(Math.abs(end.getTime() - saved.getEffectiveEndTime().getTime()) < 1000);
        }

    }

    private void clearTestDataAndCache() {
        filterConfigMapper.deleteByStorageId(TEST_STORAGE_ID);
        Cache cache = cacheManager.getCache("filterConfig");
        if (cache != null) {
            cache.clear();
        }
    }

    /**
     * 创建测试用的 FilterConfig
     */
    private FilterConfig createFilterConfig(String expression, FilterConfigHiddenModeEnum mode) {
        FilterConfig config = new FilterConfig();
        config.setStorageId(TEST_STORAGE_ID);
        config.setExpression(expression);
        config.setMode(mode);
        config.setDescription("测试规则");
        return config;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.filter.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            FilterConfigService.class,
            FilterConfigQueryService.class,
            FilterConfigCommandService.class,
            StorageRuleMatchModeAssembler.class
    })
    static class TestApplication {
    }

}