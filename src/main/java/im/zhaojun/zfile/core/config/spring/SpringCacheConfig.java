package im.zhaojun.zfile.core.config.spring;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.cache.autoconfigure.CacheManagerCustomizer;
import org.springframework.boot.cache.autoconfigure.CacheManagerCustomizers;
import org.springframework.boot.cache.autoconfigure.CacheProperties;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JdkSerializationRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.util.LinkedHashSet;

/**
 * Spring Cache 相关配置。
 *
 * @author zhaojun
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(CacheProperties.class)
public class SpringCacheConfig {

    @Value("${zfile.dbCache.enable:true}")
    private Boolean dbCacheEnable;

    /**
     * 根据应用实际启动环境选择本地缓存或 Redis 缓存。
     *
     * @param   redisRuntimeMode
     *          Redis 运行模式
     * @param   redisConnectionFactoryProvider
     *          Redis 连接工厂提供者
     * @param   cacheProperties
     *          Spring Cache 配置
     * @param   redisCacheConfigurationProvider
     *          Redis 缓存配置提供者
     * @param   redisCacheManagerBuilderCustomizerProvider
     *          Redis 缓存管理器构建器自定义器提供者
     * @param   cacheManagerCustomizerProvider
     *          缓存管理器自定义器提供者
     * @param   resourceLoader
     *          资源加载器
     *
     * @return  当前运行模式对应的缓存管理器
     */
    @Bean
    public CacheManager cacheManager(RedisRuntimeMode redisRuntimeMode,
                                     ObjectProvider<RedisConnectionFactory> redisConnectionFactoryProvider,
                                     CacheProperties cacheProperties,
                                     ObjectProvider<RedisCacheConfiguration> redisCacheConfigurationProvider,
                                     ObjectProvider<RedisCacheManagerBuilderCustomizer> redisCacheManagerBuilderCustomizerProvider,
                                     ObjectProvider<CacheManagerCustomizer<?>> cacheManagerCustomizerProvider,
                                     ResourceLoader resourceLoader) {
        if (redisRuntimeMode.isRedisConfigured()) {
            return createRedisCacheManager(redisConnectionFactoryProvider.getObject(), cacheProperties,
                    redisCacheConfigurationProvider, redisCacheManagerBuilderCustomizerProvider,
                    cacheManagerCustomizerProvider, resourceLoader);
        }
        return BooleanUtils.isNotTrue(dbCacheEnable)
                ? new NoOpCacheManager()
                : new TransactionAwareCacheManagerProxy(new ConcurrentMapCacheManager());
    }

    private CacheManager createRedisCacheManager(RedisConnectionFactory connectionFactory,
                                                 CacheProperties cacheProperties,
                                                 ObjectProvider<RedisCacheConfiguration> redisCacheConfigurationProvider,
                                                 ObjectProvider<RedisCacheManagerBuilderCustomizer> builderCustomizerProvider,
                                                 ObjectProvider<CacheManagerCustomizer<?>> cacheManagerCustomizerProvider,
                                                 ResourceLoader resourceLoader) {
        RedisCacheConfiguration configuration = redisCacheConfigurationProvider.getIfAvailable(
                () -> createRedisCacheConfiguration(cacheProperties, resourceLoader));
        // 与本地缓存一致，事务中的写入和清除在提交后生效，避免提交前被并发请求以旧数据回填或缓存回滚的数据。
        RedisCacheManager.RedisCacheManagerBuilder builder = RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(configuration)
                .transactionAware();
        if (!cacheProperties.getCacheNames().isEmpty()) {
            builder.initialCacheNames(new LinkedHashSet<>(cacheProperties.getCacheNames()));
        }
        if (cacheProperties.getRedis().isEnableStatistics()) {
            builder.enableStatistics();
        }
        builderCustomizerProvider.orderedStream().forEach(customizer -> customizer.customize(builder));

        RedisCacheManager cacheManager = builder.build();
        CacheManagerCustomizers customizers = new CacheManagerCustomizers(
                cacheManagerCustomizerProvider.orderedStream().toList());
        return customizers.customize(cacheManager);
    }

    private RedisCacheConfiguration createRedisCacheConfiguration(CacheProperties cacheProperties,
                                                                  ResourceLoader resourceLoader) {
        CacheProperties.Redis redisProperties = cacheProperties.getRedis();
        RedisCacheConfiguration configuration = RedisCacheConfiguration.defaultCacheConfig()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new JdkSerializationRedisSerializer(resourceLoader.getClassLoader())));
        if (redisProperties.getTimeToLive() != null) {
            configuration = configuration.entryTtl(redisProperties.getTimeToLive());
        }
        if (redisProperties.getKeyPrefix() != null) {
            configuration = configuration.prefixCacheNameWith(redisProperties.getKeyPrefix());
        }
        if (!redisProperties.isCacheNullValues()) {
            configuration = configuration.disableCachingNullValues();
        }
        if (!redisProperties.isUseKeyPrefix()) {
            configuration = configuration.disableKeyPrefix();
        }
        return configuration;
    }

}