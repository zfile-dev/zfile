package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * ShortLink 查询/命令缓存集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = ShortLinkQueryCommandIntegrationTest.TestApplication.class,
        webEnvironment = WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("ShortLink 查询命令集成测试")
class ShortLinkQueryCommandIntegrationTest {

    private static final String TEST_SHORT_KEY = "short-del";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.link.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            ShortLinkQueryService.class,
            ShortLinkCommandService.class
    })
    static class TestApplication {
    }

    @Autowired
    private ShortLinkQueryService shortLinkQueryService;

    @Autowired
    private ShortLinkCommandService shortLinkCommandService;

    @Autowired
    private ShortLinkMapper shortLinkMapper;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        clearCacheAndData();
    }

    @AfterEach
    void tearDown() {
        clearCacheAndData();
    }

    @Nested
    @DisplayName("缓存失效")
    class CacheEvictTest {

        @Test
        @DisplayName("删除后再次查询应命中空结果")
        void findByKey_afterRemove_shouldMissCache() {
            ShortLink shortLink = createShortLink();
            shortLinkMapper.insert(shortLink);

            ShortLink cachedBefore = shortLinkQueryService.findByKey(TEST_SHORT_KEY);
            assertEquals(TEST_SHORT_KEY, cachedBefore.getShortKey());

            shortLinkCommandService.removeById(shortLink.getId());

            ShortLink cachedAfter = shortLinkQueryService.findByKey(TEST_SHORT_KEY);
            assertNull(cachedAfter);
        }

    }

    private ShortLink createShortLink() {
        ShortLink shortLink = new ShortLink();
        shortLink.setStorageId(1);
        shortLink.setShortKey(TEST_SHORT_KEY);
        shortLink.setUrl("/docs/report.pdf");
        shortLink.setCreateDate(new Date());
        shortLink.setExpireDate(new Date(System.currentTimeMillis() + 60_000));
        shortLink.setUserId(2);
        return shortLink;
    }

    private void clearCacheAndData() {
        ShortLink shortLink = shortLinkMapper.findByKey(TEST_SHORT_KEY);
        if (shortLink != null) {
            shortLinkMapper.deleteById(shortLink.getId());
        }
        Cache cache = cacheManager.getCache("shortLink");
        if (cache != null) {
            cache.clear();
        }
    }

}