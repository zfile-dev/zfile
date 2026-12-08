package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.security.mapper.SaTokenDataMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Sa-Token DAO 运行时选择测试。
 *
 * @author zhaojun
 */
@DisplayName("Sa-Token DAO 运行时选择")
class SaTokenDaoRuntimeConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(SaTokenDaoRuntimeConfiguration.class, RedisRuntimeMode.class)
            .withBean(SaTokenDataMapper.class, () -> mock(SaTokenDataMapper.class));

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "")
    @DisplayName("Redis host 未配置或为空字符串时选择数据库 DAO")
    void redisHostMissingOrEmpty_shouldUseDatabaseDao(String host) {
        ApplicationContextRunner runner = host == null
                ? contextRunner : contextRunner.withPropertyValues("spring.data.redis.host=" + host);

        runner.run(context -> {
            assertThat(context).hasSingleBean(SaTokenDao.class);
            assertThat(context.getBean(SaTokenDao.class)).isInstanceOf(SaTokenDaoDatabaseJackson.class);
        });
    }

    @Test
    @DisplayName("Redis host 有文本时选择 Redis DAO")
    void redisHostHasText_shouldUseRedisDao() {
        contextRunner
                .withPropertyValues("spring.data.redis.host=127.0.0.1")
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(SaTokenDao.class);
                    assertThat(context.getBean(SaTokenDao.class)).isInstanceOf(SaTokenDaoRedisJackson.class);
                });
    }

    @Test
    @DisplayName("Redis 模式缺少连接工厂时启动失败")
    void redisHostHasText_withoutConnectionFactory_shouldFail() {
        contextRunner.withPropertyValues("spring.data.redis.host=127.0.0.1")
                .run(context -> assertThat(context).hasFailed());
    }

}