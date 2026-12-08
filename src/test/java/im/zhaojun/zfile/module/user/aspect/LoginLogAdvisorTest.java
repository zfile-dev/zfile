package im.zhaojun.zfile.module.user.aspect;

import im.zhaojun.zfile.core.annotation.LoginLogging;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.testutil.ObjectProviderTestSupport;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link LoginLogAdvisor} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LoginLogAdvisor 单元测试")
class LoginLogAdvisorTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private LoginLogService loginLogService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private MethodInvocation invocation;

    private LoginLogAdvisor loginLogAdvisor;

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader(HttpHeaders.USER_AGENT, "JUnit");
        request.addHeader(HttpHeaders.REFERER, "https://example.com/login");

        loginLogAdvisor = new LoginLogAdvisor(
                ObjectProviderTestSupport.of(systemConfigService),
                ObjectProviderTestSupport.of(loginLogService),
                ObjectProviderTestSupport.of(auditLogService),
                request);
    }

    @Nested
    @DisplayName("recordLogin")
    class RecordLoginTest {

        @Test
        @DisplayName("关闭登录日志时不应保存日志")
        void recordLogin_modeOff_shouldSkipSaveLog() throws Throwable {
            Object result = new Object();
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.OFF));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn(result);

            Object actual = loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertSame(result, actual);
            verify(loginLogService, never()).save(any());
            Map<String, Object> detail = captureSuccessAuditDetail();
            assertEquals("PASSWORD", detail.get("method"));
            assertEquals("admin", detail.get("targetUsername"));
            assertFalse(detail.containsKey("message"));
        }

        @Test
        @DisplayName("记录全部时应保存原始登录信息")
        void recordLogin_modeAllSuccess_shouldSaveOriginalPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn("ok");

            Object actual = loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertEquals("ok", actual);
            LoginLog loginLog = captureSavedLog();
            assertEquals("admin", loginLog.getUsername());
            assertEquals("secret", loginLog.getPassword());
            assertEquals(LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT, loginLog.getResult());
            assertEquals("JUnit", loginLog.getUserAgent());
            assertEquals("https://example.com/login", loginLog.getReferer());
            assertNotNull(loginLog.getCreateTime());
            Map<String, Object> detail = captureSuccessAuditDetail();
            assertEquals("PASSWORD", detail.get("method"));
            assertEquals("admin", detail.get("targetUsername"));
        }

        @Test
        @DisplayName("仅忽略成功密码时登录成功应脱敏密码")
        void recordLogin_ignoreSuccessPwdSuccess_shouldMaskPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.IGNORE_SUCCESS_PWD));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn("ok");

            loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertEquals("******", captureSavedLog().getPassword());
        }

        @Test
        @DisplayName("仅忽略成功密码时账号或密码错误应保留密码")
        void recordLogin_ignoreSuccessPwdAccountOrPasswordError_shouldKeepPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.IGNORE_SUCCESS_PWD));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            BizException loginFailure = new BizException(ErrorCode.BIZ_LOGIN_ERROR);
            when(invocation.proceed()).thenThrow(loginFailure);

            BizException exception = assertThrows(BizException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertSame(loginFailure, exception);
            LoginLog loginLog = captureSavedLog();
            assertEquals("secret", loginLog.getPassword());
            assertEquals(ErrorCode.BIZ_LOGIN_ERROR.getMessage(), loginLog.getResult());
            Map<String, Object> detail = captureFailAuditDetail();
            assertEquals("PASSWORD", detail.get("method"));
            assertEquals("admin", detail.get("targetUsername"));
            assertEquals(ErrorCode.BIZ_LOGIN_ERROR.getMessage(), detail.get("message"));
        }

        @Test
        @DisplayName("仅忽略成功密码时账号密码错误应记录解密后的密码")
        void recordLogin_ignoreSuccessPwdAccountOrPasswordError_shouldSaveDecryptedPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.IGNORE_SUCCESS_PWD));
            UserLoginRequest request = loginRequest();
            request.setPassword(PasswordTransferCryptoService.ENCRYPT_PREFIX + "cipher-text");
            when(invocation.getArguments()).thenReturn(new Object[] { request });
            BizException loginFailure = new BizException(ErrorCode.BIZ_LOGIN_ERROR);
            when(invocation.proceed()).thenAnswer(invocation -> {
                request.setPassword("decrypted-password");
                throw loginFailure;
            });

            assertThrows(BizException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertEquals("decrypted-password", captureSavedLog().getPassword());
        }

        @Test
        @DisplayName("传输密文解密失败时不应把 RSA 密文写入日志")
        void recordLogin_passwordDecryptFailure_shouldMaskEncryptedPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            UserLoginRequest request = loginRequest();
            request.setPassword(PasswordTransferCryptoService.ENCRYPT_PREFIX + "invalid-cipher-text");
            when(invocation.getArguments()).thenReturn(new Object[] { request });
            when(invocation.proceed()).thenThrow(new BizException(ErrorCode.BIZ_PASSWORD_DECRYPT_FAILED));

            assertThrows(BizException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertEquals("******", captureSavedLog().getPassword());
        }

        @Test
        @DisplayName("仅忽略成功密码时验证码错误应脱敏密码")
        void recordLogin_ignoreSuccessPwdVerifyCodeError_shouldMaskPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.IGNORE_SUCCESS_PWD));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            BizException loginFailure = new BizException(ErrorCode.BIZ_VERIFY_CODE_ERROR);
            when(invocation.proceed()).thenThrow(loginFailure);

            BizException exception = assertThrows(BizException.class,
                    () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertSame(loginFailure, exception);
            LoginLog loginLog = captureSavedLog();
            assertEquals("******", loginLog.getPassword());
            assertEquals(ErrorCode.BIZ_VERIFY_CODE_ERROR.getMessage(), loginLog.getResult());
        }

        @Test
        @DisplayName("忽略全部密码时登录失败也应脱敏密码")
        void recordLogin_ignoreAllPwdFailure_shouldMaskPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.IGNORE_ALL_PWD));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            RuntimeException loginFailure = new RuntimeException("密码错误");
            when(invocation.proceed()).thenThrow(loginFailure);

            assertThrows(RuntimeException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            LoginLog loginLog = captureSavedLog();
            assertEquals("******", loginLog.getPassword());
            assertEquals("密码错误", loginLog.getResult());
        }

        @Test
        @DisplayName("登录日志模式为 null (数据库值为空或非法) 时登录成功也应脱敏密码")
        void recordLogin_nullModeSuccess_shouldMaskPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(null));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn("ok");

            loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertEquals("******", captureSavedLog().getPassword());
        }

        @Test
        @DisplayName("登录日志模式为 null 时账号密码错误也应脱敏密码")
        void recordLogin_nullModeAccountOrPasswordError_shouldMaskPassword() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(null));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenThrow(new BizException(ErrorCode.BIZ_LOGIN_ERROR));

            assertThrows(BizException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertEquals("******", captureSavedLog().getPassword());
        }

        @Test
        @DisplayName("loginLogService.save 抛异常不应替换原始返回值")
        void recordLogin_loginLogSaveThrows_doesNotReplaceOriginalReturn() throws Throwable {
            Object result = new Object();
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn(result);
            doThrow(new RuntimeException("db error")).when(loginLogService).save(any());

            Object actual = loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertSame(result, actual);
            verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_SUCCESS),
                    eq("USER"), isNull(), eq("admin"), eq("用户登录成功"), any());
        }

        @Test
        @DisplayName("loginLogService.save 抛异常不应替换原始 Throwable")
        void recordLogin_loginLogSaveThrowsOnFailure_doesNotReplaceOriginalThrowable() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            RuntimeException loginFailure = new RuntimeException("密码错误");
            when(invocation.proceed()).thenThrow(loginFailure);
            doThrow(new RuntimeException("db error")).when(loginLogService).save(any());

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertSame(loginFailure, exception);
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL),
                    eq("USER"), isNull(), eq("admin"), eq("用户登录失败"), any());
        }

        // Error 也必须被 safeRun 吞掉, 不能只覆盖 Exception
        @ParameterizedTest
        @MethodSource("auditFailures")
        @DisplayName("auditLogService 抛 Exception 或 Error 不应破坏正常登录返回值")
        void recordLogin_auditLogThrows_doesNotBreakResponse(Throwable auditFailure) throws Throwable {
            Object result = new Object();
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            when(invocation.proceed()).thenReturn(result);
            doThrow(auditFailure).when(auditLogService)
                    .success(any(), any(), any(), any(), any(), any());

            Object actual = loginLogAdvisor.recordLogin(invocation, "PASSWORD");

            assertSame(result, actual);
        }

        @Test
        @DisplayName("auditLogService 抛异常不应替换原始 Throwable")
        void recordLogin_auditLogThrowsOnFailure_doesNotReplaceOriginalThrowable() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            RuntimeException loginFailure = new RuntimeException("密码错误");
            when(invocation.proceed()).thenThrow(loginFailure);
            doThrow(new RuntimeException("audit error")).when(auditLogService)
                    .fail(any(), any(), any(), any(), any(), any());

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            assertSame(loginFailure, exception);
        }

        @Test
        @DisplayName("登录失败 detail 中异常消息使用 sanitizeAuditMessage 脱敏完整 URL")
        void recordLogin_failureDetailMessage_isSanitizedAuditMessage() throws Throwable {
            when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.ALL));
            when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
            // 完整 URL 应被 sanitizeAuditMessage 替换为 [URL], token=abc 应被掩码
            String rawMsg = "调用 https://example.com/api?token=abc&user=foo 失败";
            when(invocation.proceed()).thenThrow(new RuntimeException(rawMsg));

            assertThrows(RuntimeException.class, () -> loginLogAdvisor.recordLogin(invocation, "PASSWORD"));

            Map<String, Object> detail = captureFailAuditDetail();
            String sanitized = (String) detail.get("message");
            assertNotNull(sanitized);
            // 与 LogSanitizer.sanitizeAuditMessage 实际实现保持一致，避免硬编码具体字符串
            String expected = LogSanitizer.sanitizeAuditMessage(rawMsg);
            assertEquals(expected, sanitized);
            assertFalse(sanitized.contains("https://example.com/api"),
                    "完整 URL 应被脱敏, 实际: " + sanitized);
            assertFalse(sanitized.contains("token=abc"),
                    "token 值应被掩码, 实际: " + sanitized);
        }

        static Stream<Throwable> auditFailures() {
            return Stream.of(new RuntimeException("audit error"), new OutOfMemoryError("simulated"));
        }

    }

    @Test
    @DisplayName("invoke 按 @LoginLogging 的 method 值记录登录方式")
    void invoke_usesAnnotationMethod() throws Throwable {
        when(systemConfigService.getSystemConfig()).thenReturn(config(LoginLogModeEnum.OFF));
        when(invocation.getArguments()).thenReturn(new Object[] { loginRequest() });
        when(invocation.proceed()).thenReturn("ok");
        Method ldapMethod = getClass().getDeclaredMethod("ldapSample");
        when(invocation.getMethod()).thenReturn(ldapMethod);

        Object actual = loginLogAdvisor.invoke(invocation);

        assertEquals("ok", actual);
        assertEquals("LDAP", captureSuccessAuditDetail().get("method"));
    }

    @Test
    @DisplayName("切点仅匹配带 @LoginLogging 的方法")
    void pointcut_matchesOnlyAnnotatedMethod() throws NoSuchMethodException {
        Method annotated = getClass().getDeclaredMethod("ldapSample");
        Method plain = getClass().getDeclaredMethod("plainSample");

        assertTrue(loginLogAdvisor.getPointcut().getMethodMatcher().matches(annotated, getClass()));
        assertFalse(loginLogAdvisor.getPointcut().getMethodMatcher().matches(plain, getClass()));
    }

    @LoginLogging(method = "LDAP")
    void ldapSample() {
    }

    void plainSample() {
    }

    private SystemConfigDTO config(LoginLogModeEnum loginLogMode) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setLoginLogMode(loginLogMode);
        return systemConfig;
    }

    private UserLoginRequest loginRequest() {
        UserLoginRequest request = new UserLoginRequest();
        request.setUsername("admin");
        request.setPassword("secret");
        return request;
    }

    private LoginLog captureSavedLog() {
        ArgumentCaptor<LoginLog> captor = ArgumentCaptor.forClass(LoginLog.class);
        verify(loginLogService).save(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureSuccessAuditDetail() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_SUCCESS),
                eq("USER"), isNull(), eq("admin"), eq("用户登录成功"), captor.capture());
        return (Map<String, Object>) captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureFailAuditDetail() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL),
                eq("USER"), isNull(), eq("admin"), eq("用户登录失败"), captor.capture());
        return (Map<String, Object>) captor.getValue();
    }

}