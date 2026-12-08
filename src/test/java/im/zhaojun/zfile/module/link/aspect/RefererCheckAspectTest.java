package im.zhaojun.zfile.module.link.aspect;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.enums.RefererTypeEnum;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Referer 防盗链切面")
class RefererCheckAspectTest {

    private final SystemConfigService systemConfigService = mock(SystemConfigService.class);

    @Nested
    @DisplayName("around")
    class AroundTest {

        @Test
        @DisplayName("关闭防盗链时直接放行")
        void around_refererOff_shouldProceed() throws Throwable {
            TestContext context = createContext(config(RefererTypeEnum.OFF, false, ""));

            Object result = context.aspect.around(context.point);

            assertEquals("ok", result);
            verify(context.point).proceed();
        }

        @Test
        @DisplayName("不允许空 Referer 时重定向 forbidden")
        void around_emptyRefererNotAllowed_shouldRedirect() throws Throwable {
            TestContext context = createContext(config(RefererTypeEnum.WHITE_LIST, false, "https://site.example/**"));

            Object result = context.aspect.around(context.point);

            assertNull(result);
            assertEquals("/forbidden", context.response.getRedirectedUrl());
            verify(context.point, never()).proceed();
        }

        @Test
        @DisplayName("允许空 Referer 时直接放行")
        void around_emptyRefererAllowed_shouldProceed() throws Throwable {
            TestContext context = createContext(config(RefererTypeEnum.WHITE_LIST, true, "https://site.example/**"));

            Object result = context.aspect.around(context.point);

            assertEquals("ok", result);
            verify(context.point).proceed();
        }

        @Test
        @DisplayName("白名单未命中时重定向 forbidden")
        void around_whiteListMiss_shouldRedirect() throws Throwable {
            TestContext context = createContext(config(RefererTypeEnum.WHITE_LIST, false, "https://site.example/**"));
            context.request.addHeader(HttpHeaders.REFERER, "https://other.example/file");

            Object result = context.aspect.around(context.point);

            assertNull(result);
            assertEquals("/forbidden", context.response.getRedirectedUrl());
            verify(context.point, never()).proceed();
        }

        @Test
        @DisplayName("黑名单命中时重定向 forbidden")
        void around_blackListHit_shouldRedirect() throws Throwable {
            TestContext context = createContext(config(RefererTypeEnum.BLACK_LIST, false, "https://bad.example/**"));
            context.request.addHeader(HttpHeaders.REFERER, "https://bad.example/file");

            Object result = context.aspect.around(context.point);

            assertNull(result);
            assertEquals("/forbidden", context.response.getRedirectedUrl());
            verify(context.point, never()).proceed();
        }

    }

    @Test
    @DisplayName("返回第一个匹配的 Ant 表达式")
    void containsPathMatcher_firstMatchedPattern() {
        RefererCheckAspect aspect = new RefererCheckAspect(new MockHttpServletRequest(), new MockHttpServletResponse(),
                systemConfigService);

        String result = aspect.containsPathMatcher(List.of("https://a.example/**", "https://b.example/**"),
                "https://b.example/docs/a.txt");

        assertEquals("https://b.example/**", result);
    }

    private TestContext createContext(SystemConfigDTO systemConfig) throws Throwable {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/file/a.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefererCheckAspect aspect = new RefererCheckAspect(request, response, systemConfigService);
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        when(point.proceed()).thenReturn("ok");
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(systemConfigService.getForbiddenUrl()).thenReturn("/forbidden");
        return new TestContext(aspect, request, response, point);
    }

    private SystemConfigDTO config(RefererTypeEnum refererType, boolean refererAllowEmpty, String refererValue) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setRefererType(refererType);
        systemConfig.setRefererAllowEmpty(refererAllowEmpty);
        systemConfig.setRefererValue(refererValue);
        return systemConfig;
    }

    private record TestContext(RefererCheckAspect aspect, MockHttpServletRequest request,
                               MockHttpServletResponse response, ProceedingJoinPoint point) {
    }

}