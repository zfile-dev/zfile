package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.password.mapper.PasswordConfigMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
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
 * {@link PasswordConfigCommandService} 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = PasswordConfigCommandServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("PasswordConfigCommandService 集成测试")
class PasswordConfigCommandServiceIntegrationTest {

    private static final Integer TEST_STORAGE_ID = 99998;

    @Autowired
    private PasswordConfigCommandService passwordConfigCommandService;

    @Autowired
    private PasswordConfigQueryService passwordConfigQueryService;

    @Autowired
    private PasswordConfigMapper passwordConfigMapper;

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
            passwordConfigCommandService.batchSave(TEST_STORAGE_ID, List.of(
                    createPasswordConfig("/private/**", "private-password"),
                    createPasswordConfig("/docs/**", "docs-password"),
                    createPasswordConfig("/**", "default-password")
            ));

            List<PasswordConfig> result = passwordConfigQueryService.findByStorageId(TEST_STORAGE_ID);

            assertEquals(List.of("/private/**", "/docs/**", "/**"),
                    result.stream().map(PasswordConfig::getExpression).toList());
        }

        @Test
        @DisplayName("批量保存后应清理查询缓存")
        void batchSave_shouldEvictQueryCache() {
            passwordConfigMapper.insert(createPasswordConfig("/old/**", "old-password"));

            List<PasswordConfig> cachedBefore = passwordConfigQueryService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedBefore.size());
            assertEquals("/old/**", cachedBefore.get(0).getExpression());

            passwordConfigCommandService.batchSave(TEST_STORAGE_ID, List.of(
                    createPasswordConfig("/new/**", "new-password")
            ));

            List<PasswordConfig> cachedAfter = passwordConfigQueryService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, cachedAfter.size());
            assertEquals("/new/**", cachedAfter.get(0).getExpression());
            assertEquals(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS, cachedAfter.get(0).getMatchMode());
            assertEquals("/new", cachedAfter.get(0).getMatchTarget());
            assertEquals("new-password", cachedAfter.get(0).getPassword());
        }

        @Test
        @DisplayName("批量保存生效时间区间后应正确回显(覆盖 V110 迁移新列)")
        void batchSave_withEffectiveTimeRange_shouldPersist() {
            PasswordConfig config = createPasswordConfig("/secret/**", "pwd");
            Date start = new Date(1_700_000_000_000L);
            Date end = new Date(1_800_000_000_000L);
            config.setEffectiveStartTime(start);
            config.setEffectiveEndTime(end);

            passwordConfigCommandService.batchSave(TEST_STORAGE_ID, List.of(config));

            List<PasswordConfig> result = passwordConfigQueryService.findByStorageId(TEST_STORAGE_ID);
            assertEquals(1, result.size());
            PasswordConfig saved = result.get(0);
            assertNotNull(saved.getEffectiveStartTime());
            assertNotNull(saved.getEffectiveEndTime());
            // 用 epoch 毫秒比较, 容差 1 秒, 规避 SQLite datetime 时区/精度差异
            assertTrue(Math.abs(start.getTime() - saved.getEffectiveStartTime().getTime()) < 1000);
            assertTrue(Math.abs(end.getTime() - saved.getEffectiveEndTime().getTime()) < 1000);
        }

    }

    private void clearTestDataAndCache() {
        passwordConfigMapper.deleteByStorageId(TEST_STORAGE_ID);
        Cache cache = cacheManager.getCache("passwordConfig");
        if (cache != null) {
            cache.clear();
        }
    }

    private PasswordConfig createPasswordConfig(String expression, String password) {
        PasswordConfig passwordConfig = new PasswordConfig();
        passwordConfig.setStorageId(TEST_STORAGE_ID);
        passwordConfig.setExpression(expression);
        passwordConfig.setPassword(password);
        passwordConfig.setDescription("测试密码规则");
        return passwordConfig;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.password.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            PasswordConfigQueryService.class,
            PasswordConfigCommandService.class,
            PasswordRuleAssembler.class
    })
    static class TestApplication {
    }

}