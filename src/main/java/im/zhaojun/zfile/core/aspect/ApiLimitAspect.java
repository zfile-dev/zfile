package im.zhaojun.zfile.core.aspect;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 接口限流切面, 通过注解 {@link ApiLimit} 进行限流.
 *
 * @author zhaojun
 */
@Aspect
@Component
public class ApiLimitAspect {

    private final TimedCache<String, AtomicLong> apiLimitTimedCache = CacheUtil.newTimedCache(1000);

    private static final String API_LIMIT_KEY_PREFIX = "api_limit_";

    /**
     * 在目标方法执行前按客户端 IP 和方法名执行限流校验.
     *
     * @param   joinPoint
     *          当前连接点
     * @param   apiLimit
     *          限流配置
     */
    @Before("@annotation(apiLimit)")
    public void before(JoinPoint joinPoint, ApiLimit apiLimit) {
        String methodName = joinPoint.getSignature().getName();
        int timeout = apiLimit.timeout();
        TimeUnit timeUnit = apiLimit.timeUnit();
        long millis = timeUnit.toMillis(timeout);
        long maxCount = apiLimit.maxCount();

        String ip = ClientIpUtils.getRequiredClientIp();

        String key = API_LIMIT_KEY_PREFIX.concat(ip).concat(methodName);
        synchronized (apiLimitTimedCache) {
            AtomicLong counter = apiLimitTimedCache.get(key, false);
            if (counter == null) {
                apiLimitTimedCache.put(key, new AtomicLong(1), millis);
            } else if (counter.incrementAndGet() > maxCount) {
                throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT);
            }
        }
    }

}