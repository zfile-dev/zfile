package im.zhaojun.zfile.module.user.service.login;

import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录参数增强工具测试.
 *
 * @author zhaojun
 */
class LoginParameterEnricherTest {

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("有请求上下文")
    class WithRequestContext {

        @Test
        @DisplayName("追加 IP/UA/登录时间终端元数据且不覆盖既有超时设置")
        void enrichWithTerminalInfo_setsIpUaLoginTime() {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
            request.setRemoteAddr("203.0.113.7");
            request.addHeader(HttpHeaders.USER_AGENT, "JUnit-Agent/1.0");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, new MockHttpServletResponse()));

            long before = System.currentTimeMillis();
            SaLoginParameter param = new SaLoginParameter().setTimeout(3600L);
            SaLoginParameter returned = LoginParameterEnricher.enrichWithTerminalInfo(param, null);
            long after = System.currentTimeMillis();

            // 返回同一对象，便于链式调用
            assertSame(param, returned);
            // 既有超时设置必须保留（增强是追加而非替换）
            assertEquals(3600L, param.getTimeout());

            assertEquals("203.0.113.7", param.getTerminalExtra(LoginParameterEnricher.EXTRA_IP));
            assertEquals("JUnit-Agent/1.0", param.getTerminalExtra(LoginParameterEnricher.EXTRA_UA));

            Object loginTime = param.getTerminalExtra(LoginParameterEnricher.EXTRA_LOGIN_TIME);
            assertNotNull(loginTime);
            long loginTimeMillis = (Long) loginTime;
            assertTrue(loginTimeMillis >= before && loginTimeMillis <= after);
        }

    }

    @Nested
    @DisplayName("无请求上下文")
    class WithoutRequestContext {

        @Test
        @DisplayName("跳过元数据写入但不抛异常且登录参数可用")
        void enrichWithTerminalInfo_noRequestContext_skipsGracefully() {
            RequestContextHolder.resetRequestAttributes();

            SaLoginParameter param = new SaLoginParameter().setTimeout(7200L);
            SaLoginParameter returned = assertDoesNotThrow(() -> LoginParameterEnricher.enrichWithTerminalInfo(param, null));

            assertSame(param, returned);
            // 无上下文时不写任何终端元数据，登录参数其余设置不受影响
            assertEquals(7200L, param.getTimeout());
            assertNull(param.getTerminalExtra(LoginParameterEnricher.EXTRA_IP));
            assertNull(param.getTerminalExtra(LoginParameterEnricher.EXTRA_UA));
            assertNull(param.getTerminalExtra(LoginParameterEnricher.EXTRA_LOGIN_TIME));
        }

        @Test
        @DisplayName("入参为 null 时原样返回 null 不抛异常")
        void enrichWithTerminalInfo_nullParam_returnsNull() {
            assertNull(assertDoesNotThrow(() -> LoginParameterEnricher.enrichWithTerminalInfo(null, null)));
        }

    }

}