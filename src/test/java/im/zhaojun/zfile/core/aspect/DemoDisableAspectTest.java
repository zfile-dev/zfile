package im.zhaojun.zfile.core.aspect;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * {@link DemoDisableAspect} 运行时演示站限制测试。
 *
 * @author zhaojun
 */
@DisplayName("DemoDisableAspect 运行时限制测试")
class DemoDisableAspectTest {

    private DemoDisableAspect aspect;

    private ZFileProperties properties;

    @BeforeEach
    void setUp() {
        properties = new ZFileProperties();
        aspect = new DemoDisableAspect(properties);
    }

    @Test
    @DisplayName("演示站环境阻断被标记操作")
    void before_demoSite_throwsDisableException() {
        properties.setDemoSite(true);

        BizException exception = assertThrows(BizException.class,
                () -> aspect.before(mock(JoinPoint.class)));

        assertEquals(ErrorCode.DEMO_SITE_DISABLE_OPERATOR.getCode(), exception.getCode());
    }

    @Test
    @DisplayName("普通环境放行被标记操作")
    void before_normalSite_proceeds() {
        properties.setDemoSite(false);

        assertDoesNotThrow(() -> aspect.before(mock(JoinPoint.class)));
    }

}