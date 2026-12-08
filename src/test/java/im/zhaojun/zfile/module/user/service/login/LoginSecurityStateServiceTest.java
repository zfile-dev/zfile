package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyStateResult;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * {@link LoginSecurityStateService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LoginSecurityStateService 单元测试")
class LoginSecurityStateServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private User2FAService user2FAService;

    private LoginSecurityStateService loginSecurityStateService;

    private SystemConfigDTO systemConfig;

    private ServletRequestAttributes requestAttributes;

    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.8");
        requestAttributes = new ServletRequestAttributes(request, new MockHttpServletResponse());
        RequestContextHolder.setRequestAttributes(requestAttributes);
        systemConfig = createSystemConfig();
        loginSecurityStateService = new LoginSecurityStateService(systemConfigService, userQueryService, user2FAService);
        loginSecurityStateService.onLoginSuccess();
    }

    @AfterEach
    void tearDown() {
        loginSecurityStateService.onLoginSuccess();
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("buildVerifyState")
    class BuildVerifyStateTest {

        @Test
        @DisplayName("失败达到阈值后应要求图形验证码、2FA 并标记 IP 锁定")
        void buildVerifyState_afterFailures_shouldRequireCaptchaTwoFactorAndLockIp() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(user2FAService.isEnabled(10)).thenReturn(true);

            loginSecurityStateService.onLoginFailure();
            LoginVerifyStateResult beforeThreshold = loginSecurityStateService.buildVerifyState("demo");
            loginSecurityStateService.onLoginFailure();
            LoginVerifyStateResult afterThreshold = loginSecurityStateService.buildVerifyState("demo");

            assertFalse(beforeThreshold.getRequireImageCaptcha());
            assertFalse(beforeThreshold.getIpLocked());
            assertTrue(afterThreshold.getRequireImageCaptcha());
            assertTrue(afterThreshold.getRequireTwoFactor());
            assertTrue(afterThreshold.getRequireTurnstile());
            assertEquals("site-key", afterThreshold.getTurnstileSiteKey());
            assertTrue(afterThreshold.getIpLocked());
            assertTrue(afterThreshold.getRetryAfterSeconds() > 0);
        }

        @Test
        @DisplayName("登录成功后应清理失败计数和锁定状态")
        void buildVerifyState_afterSuccess_shouldClearFailureState() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(user2FAService.isEnabled(10)).thenReturn(false);
            loginSecurityStateService.onLoginFailure();
            loginSecurityStateService.onLoginFailure();

            loginSecurityStateService.onLoginSuccess();
            LoginVerifyStateResult result = loginSecurityStateService.buildVerifyState("demo");

            assertFalse(result.getRequireImageCaptcha());
            assertFalse(result.getRequireTwoFactor());
            assertFalse(result.getIpLocked());
            assertEquals(0L, result.getRetryAfterSeconds());
        }

        @Test
        @DisplayName("并发登录失败不应丢失验证码失败计数")
        void buildVerifyState_concurrentFailures_shouldKeepAllCounts() throws Exception {
            int failureCount = 64;
            systemConfig.setLoginCaptchaFailThreshold(failureCount);
            systemConfig.setLoginIpLockEnabled(false);
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
            ExecutorService executor = Executors.newFixedThreadPool(8);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            try {
                for (int i = 0; i < failureCount; i++) {
                    futures.add(executor.submit(() -> {
                        start.await();
                        RequestContextHolder.setRequestAttributes(requestAttributes);
                        try {
                            loginSecurityStateService.onLoginFailure();
                        } finally {
                            RequestContextHolder.resetRequestAttributes();
                        }
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> future : futures) {
                    future.get();
                }
            } finally {
                executor.shutdownNow();
            }

            LoginVerifyStateResult result = loginSecurityStateService.buildVerifyState("demo");

            assertTrue(result.getRequireImageCaptcha());
        }

    }

    @Nested
    @DisplayName("checkLoginAllowed")
    class CheckLoginAllowedTest {

        @Test
        @DisplayName("IP 锁定时应抛出登录锁定异常")
        void checkLoginAllowed_ipLocked_shouldThrowBizException() {
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
            loginSecurityStateService.onLoginFailure();
            loginSecurityStateService.onLoginFailure();

            BizException exception = assertThrows(BizException.class,
                    () -> loginSecurityStateService.checkLoginAllowed());

            assertEquals(ErrorCode.BIZ_LOGIN_IP_LOCKED.getCode(), exception.getCode());
        }

    }

    private SystemConfigDTO createSystemConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setLoginCaptchaMode(LoginCaptchaModeEnum.AFTER_FAILURES);
        config.setLoginCaptchaFailThreshold(2);
        config.setLoginCaptchaResetWindowMinutes(1);
        config.setLoginIpLockEnabled(true);
        config.setLoginIpFailThreshold(2);
        config.setLoginIpFailWindowMinutes(1);
        config.setLoginIpLockMinutes(1);
        config.setTwoFactorEnable(true);
        config.setLoginTurnstileEnable(true);
        config.setLoginTurnstileSiteKey("site-key");
        return config;
    }

}