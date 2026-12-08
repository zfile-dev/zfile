package im.zhaojun.zfile.core.config.spring;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Spring Cache 运行时选择测试。
 *
 * @author zhaojun
 */
@DisplayName("Spring Cache 运行时选择")
class SpringCacheConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(SpringCacheConfig.class, RedisRuntimeMode.class);

    @Test
    @DisplayName("Redis host 未配置时选择事务感知本地缓存")
    void redisHostMissing_shouldUseLocalCacheManager() {
        contextRunner.run(context -> assertThat(context.getBean(CacheManager.class))
                .isInstanceOf(TransactionAwareCacheManagerProxy.class));
    }

    @Test
    @DisplayName("本地缓存禁用时选择空实现")
    void localCacheDisabled_shouldUseNoOpCacheManager() {
        contextRunner.withPropertyValues("zfile.dbCache.enable=false")
                .run(context -> assertThat(context.getBean(CacheManager.class))
                        .isInstanceOf(NoOpCacheManager.class));
    }

    @Test
    @DisplayName("Redis host 有文本时选择 Redis 缓存")
    void redisHostHasText_shouldUseRedisCacheManager() {
        contextRunner
                .withPropertyValues("spring.data.redis.host=127.0.0.1")
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> assertThat(context.getBean(CacheManager.class))
                        .isInstanceOf(RedisCacheManager.class));
    }

    @Test
    @DisplayName("Redis 缓存在事务中清除时推迟到提交后执行")
    void redisCache_evictInTransaction_shouldApplyAfterCommit() {
        RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
        when(connectionFactory.getConnection()).thenReturn(mock(RedisConnection.class, RETURNS_DEEP_STUBS));
        contextRunner
                .withPropertyValues("spring.data.redis.host=127.0.0.1")
                .withBean(RedisConnectionFactory.class, () -> connectionFactory)
                .run(context -> {
                    Cache cache = context.getBean(CacheManager.class).getCache("user");
                    TransactionSynchronizationManager.initSynchronization();
                    try {
                        cache.evict("demo");
                        verifyNoInteractions(connectionFactory);

                        TransactionSynchronizationManager.getSynchronizations()
                                .forEach(TransactionSynchronization::afterCommit);
                        verify(connectionFactory).getConnection();
                    } finally {
                        TransactionSynchronizationManager.clearSynchronization();
                    }
                });
    }

    @Test
    @DisplayName("Redis 模式缺少连接工厂时启动失败")
    void redisHostHasText_withoutConnectionFactory_shouldFail() {
        contextRunner.withPropertyValues("spring.data.redis.host=127.0.0.1")
                .run(context -> assertThat(context).hasFailed());
    }

}