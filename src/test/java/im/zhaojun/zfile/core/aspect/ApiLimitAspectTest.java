package im.zhaojun.zfile.core.aspect;

import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link ApiLimitAspect} 运行时限流测试。
 *
 * @author zhaojun
 */
@DisplayName("ApiLimitAspect 运行时限流测试")
class ApiLimitAspectTest {

    private ApiLimitAspect aspect;

    private JoinPoint joinPoint;

    private ApiLimit apiLimit;

    @BeforeEach
    void setUp() throws Exception {
        aspect = new ApiLimitAspect();
        joinPoint = mock(JoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.getName()).thenReturn("limitedEndpoint");
        when(joinPoint.getSignature()).thenReturn(signature);
        Method method = TestEndpoint.class.getDeclaredMethod("limitedEndpoint");
        apiLimit = method.getAnnotation(ApiLimit.class);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.10");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("时间窗口内首次访问放行，第二次超过阈值")
    void before_secondRequestWithinWindow_throwsTooFrequent() {
        assertDoesNotThrow(() -> aspect.before(joinPoint, apiLimit));

        BizException exception = assertThrows(BizException.class,
                () -> aspect.before(joinPoint, apiLimit));

        assertEquals(ErrorCode.BIZ_ACCESS_TOO_FREQUENT.getCode(), exception.getCode());
    }

    private static final class TestEndpoint {

        @ApiLimit(timeout = 1, timeUnit = TimeUnit.MINUTES, maxCount = 1)
        private void limitedEndpoint() {
        }

    }

}