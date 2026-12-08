package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.security.mapper.SaTokenDataMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/**
 * 根据运行环境选择 Sa-Token 会话持久化实现。
 *
 * @author zhaojun
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class SaTokenDaoRuntimeConfiguration {

    /**
     * 根据应用实际启动环境选择 Sa-Token DAO。
     *
     * @param   redisRuntimeMode
     *          Redis 运行模式
     * @param   redisConnectionFactoryProvider
     *          Redis 连接工厂提供者
     * @param   saTokenDataMapperProvider
     *          Sa-Token 数据 Mapper 提供者
     *
     * @return  当前运行模式对应的 Sa-Token DAO
     */
    @Bean(destroyMethod = "destroy")
    public SaTokenDao saTokenDao(RedisRuntimeMode redisRuntimeMode,
                                 ObjectProvider<RedisConnectionFactory> redisConnectionFactoryProvider,
                                 ObjectProvider<SaTokenDataMapper> saTokenDataMapperProvider) {
        if (redisRuntimeMode.isRedisConfigured()) {
            RedisConnectionFactory connectionFactory = redisConnectionFactoryProvider.getObject();
            log.info("Sa-Token DAO 已选择 Redis 存储");
            return SaTokenDaoRedisJackson.create(connectionFactory);
        }

        SaTokenDataMapper saTokenDataMapper = saTokenDataMapperProvider.getObject();
        log.info("Sa-Token DAO 已选择数据库存储");
        return new SaTokenDaoDatabaseJackson(saTokenDataMapper);
    }

}