package im.zhaojun.zfile.module.link.aspect;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.cache.LinkRateLimiterCache;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link LinkRateLimiterAspect} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("LinkRateLimiterAspect 单元测试")
class LinkRateLimiterAspectTest {

    private final SystemConfigService systemConfigService = mock(SystemConfigService.class);

    private final LinkRateLimiterCache linkRateLimiterCache = new LinkRateLimiterCache();

    private final ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);

    @Nested
    @DisplayName("around")
    class AroundTest {

        @Test
        @DisplayName("未配置限流时应直接放行且不写入缓存")
        void around_limitDisabled_shouldProceedWithoutCache() throws Throwable {
            LinkRateLimiterAspect aspect = createAspect("10.0.0.1");
            when(systemConfigService.getSystemConfig()).thenReturn(config(0, 0));
            when(point.proceed()).thenReturn("ok");

            Object result = aspect.around(point);

            assertEquals("ok", result);
            verify(point).proceed();
            assertEquals(0, linkRateLimiterCache.getCacheInfo().size());
        }

        @Test
        @DisplayName("首次访问应记录 IP 计数并放行")
        void around_firstAccess_shouldRecordAndProceed() throws Throwable {
            LinkRateLimiterAspect aspect = createAspect("10.0.0.2");
            when(systemConfigService.getSystemConfig()).thenReturn(config(60, 2));
            when(point.proceed()).thenReturn("ok");

            Object result = aspect.around(point);

            assertEquals("ok", result);
            assertEquals(1, linkRateLimiterCache.get("10.0.0.2", false).get());
        }

        @Test
        @DisplayName("超过阈值时应抛出访问频繁异常且不执行目标方法")
        void around_exceedLimit_shouldThrow() throws Throwable {
            LinkRateLimiterAspect aspect = createAspect("10.0.0.3");
            when(systemConfigService.getSystemConfig()).thenReturn(config(60, 1));
            when(point.proceed()).thenReturn("ok");

            aspect.around(point);
            BizException exception = assertThrows(BizException.class, () -> aspect.around(point));

            assertEquals(ErrorCode.BIZ_ACCESS_TOO_FREQUENT.getCode(), exception.getCode());
            verify(point).proceed();
        }

        @Test
        @DisplayName("不同 IP 应分别计数")
        void around_differentIp_shouldIsolateCounters() throws Throwable {
            LinkRateLimiterAspect first = createAspect("10.0.0.4");
            LinkRateLimiterAspect second = createAspect("10.0.0.5");
            when(systemConfigService.getSystemConfig()).thenReturn(config(60, 1));
            when(point.proceed()).thenReturn("ok");

            first.around(point);
            second.around(point);

            assertEquals(1, linkRateLimiterCache.get("10.0.0.4", false).get());
            assertEquals(1, linkRateLimiterCache.get("10.0.0.5", false).get());
            verify(point, org.mockito.Mockito.times(2)).proceed();
        }

    }

    private LinkRateLimiterAspect createAspect(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        return new LinkRateLimiterAspect(request, systemConfigService, linkRateLimiterCache);
    }

    private SystemConfigDTO config(Integer limitSecond, Integer downloadLimit) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setLinkLimitSecond(limitSecond);
        config.setLinkDownloadLimit(downloadLimit);
        return config;
    }

}