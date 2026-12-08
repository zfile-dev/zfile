package im.zhaojun.zfile.module.storage.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("启动时清理规则缓存")
class StorageRuleCacheInitializerTest {

    @Test
    @DisplayName("启动回调清理全部规则缓存且保留其他业务缓存")
    void run_shouldEvictRuleCachesOnly() {
        try (var context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            CacheManager manager = context.getBean(CacheManager.class);
            for (String name : List.of("filterConfig", "readmeConfig", "passwordConfig", "other")) {
                manager.getCache(name).put("rule", "/docs/*");
            }

            context.getBean(StorageRuleCacheInitializer.class).run(null);

            for (String name : List.of("filterConfig", "readmeConfig", "passwordConfig")) {
                assertNull(manager.getCache(name).get("rule"), name);
            }
            assertEquals("/docs/*", manager.getCache("other").get("rule", String.class));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableCaching(proxyTargetClass = true)
    @Import(StorageRuleCacheInitializer.class)
    static class TestConfig {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }

    }

}