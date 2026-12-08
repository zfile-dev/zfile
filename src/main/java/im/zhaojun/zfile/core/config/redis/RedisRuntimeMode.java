package im.zhaojun.zfile.core.config.redis;

import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Redis 运行模式判定器。
 *
 * @author zhaojun
 */
@Component
@RequiredArgsConstructor
public class RedisRuntimeMode {

    private static final String REDIS_HOST_PROPERTY = "spring.data.redis.host";

    private final Environment environment;

    /**
     * 判断当前运行环境是否已配置 Redis。
     *
     * @return  是否已配置 Redis
     */
    public boolean isRedisConfigured() {
        return StringUtils.hasText(environment.getProperty(REDIS_HOST_PROPERTY));
    }

}