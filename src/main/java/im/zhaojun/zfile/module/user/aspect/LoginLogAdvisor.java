package im.zhaojun.zfile.module.user.aspect;

import im.zhaojun.zfile.core.annotation.LoginLogging;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.request.LoginVerificationRequest;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Role;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.aop.Pointcut;
import org.springframework.aop.PointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 对标注 {@link LoginLogging} 的登录入口记录登录日志与审计，登录方式取注解的 method 值
 * （本地账号为 PASSWORD，LDAP 为 LDAP）。
 *
 * <p>以程序化 {@link PointcutAdvisor} 加纯 Java 注解匹配，取代 AspectJ {@code execution()} 切点：
 * {@code execution()} 切点经 AspectJ 全类型层级解析，名称混淆（{@code -H:AdvancedObfuscation}）改写第三方
 * 泛型父类型后该解析抛异常使整条切点被静默判失效，登录日志随之丢失；按注解存在性匹配不触发该解析，混淆下仍生效。
 *
 * @author zhaojun
 */
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
@Slf4j
public class LoginLogAdvisor implements PointcutAdvisor, MethodInterceptor {

    // 业务依赖只持有 ObjectProvider，原因见 FileOperatorCheckAdvisor 的字段说明。
    private final ObjectProvider<SystemConfigService> systemConfigService;

    private final ObjectProvider<LoginLogService> loginLogService;

    private final ObjectProvider<AuditLogService> auditLogService;

    private final HttpServletRequest httpServletRequest;

    public LoginLogAdvisor(ObjectProvider<SystemConfigService> systemConfigService,
                           ObjectProvider<LoginLogService> loginLogService,
                           ObjectProvider<AuditLogService> auditLogService,
                           HttpServletRequest httpServletRequest) {
        this.systemConfigService = systemConfigService;
        this.loginLogService = loginLogService;
        this.auditLogService = auditLogService;
        this.httpServletRequest = httpServletRequest;
    }

    public static final String DEFAULT_LOGIN_SUCCESS_RESULT = "登录成功";

    private static final int MAX_LOGGED_MODE_LENGTH = 50;

    private final StaticMethodMatcherPointcut pointcut = new StaticMethodMatcherPointcut() {
        @Override
        public boolean matches(Method method, Class<?> targetClass) {
            return AnnotatedElementUtils.hasAnnotation(method, LoginLogging.class);
        }
    };

    @Override
    public Pointcut getPointcut() {
        return pointcut;
    }

    @Override
    public Advice getAdvice() {
        return this;
    }

    @Override
    public boolean isPerInstance() {
        return true;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        LoginLogging loginLogging = AnnotatedElementUtils.findMergedAnnotation(invocation.getMethod(), LoginLogging.class);
        return recordLogin(invocation, loginLogging.method());
    }

    /**
     * 执行登录并记录登录日志与审计。
     *
     * @param   invocation
     *          登录方法调用
     * @param   loginMethod
     *          登录方式
     * @return  登录接口返回值
     * @throws  Throwable
     *          登录流程抛出的原始异常
     */
    Object recordLogin(MethodInvocation invocation, String loginMethod) throws Throwable {
        SystemConfigDTO systemConfig = systemConfigService.getObject().getSystemConfig();
        LoginLogModeEnum loginLogMode = systemConfig.getLoginLogMode();

        Object[] args = invocation.getArguments();
        Object arg = args[0];
        LoginVerificationRequest userLoginRequest = (LoginVerificationRequest) arg;

        LoginLog loginLog = buildLoginLog(loginLogMode, userLoginRequest);

        String msg = DEFAULT_LOGIN_SUCCESS_RESULT;
        Throwable loginFailure = null;
        try {
            return invocation.proceed();
        } catch (Throwable throwable) {
            msg = throwable.getMessage();
            loginFailure = throwable;
            throw throwable;
        } finally {
            // 任一辅助流程异常都不得替换 try 块的原 throwable / 正常返回值
            final LoginLog savedLoginLog = loginLog;
            final String finalMsg = msg;
            final Throwable finalLoginFailure = loginFailure;
            safeRun("loginLog", () -> {
                if (savedLoginLog != null) {
                    // 控制器会先将请求对象中的传输密文替换为明文，必须在 proceed 后再读取。
                    if (userLoginRequest instanceof UserLoginRequest passwordRequest) {
                        savedLoginLog.setPassword(passwordRequest.getPassword());
                        applyLoginLogPasswordMode(loginLogMode, savedLoginLog, finalLoginFailure);
                    }
                    savedLoginLog.setResult(finalMsg);
                    loginLogService.getObject().save(savedLoginLog);
                }
            });
            safeRun("auditLog", () -> recordAuditLog(
                    userLoginRequest.getUsername(), finalMsg, loginMethod));
        }
    }

    /**
     * 隔离登录辅助流程的异常，避免覆盖原始登录结果或异常.
     *
     * @param   name
     *          辅助流程名称
     * @param   runnable
     *          辅助流程
     */
    private static void safeRun(String name, Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable t) {
            log.warn("登录辅助流程 [{}] 失败", name, t);
        }
    }

    private LoginLog buildLoginLog(LoginLogModeEnum loginLogMode, LoginVerificationRequest userLoginRequest) {
        if (loginLogMode == LoginLogModeEnum.OFF) {
            return null;
        }

        LoginLog loginLog = new LoginLog();
        loginLog.setUsername(userLoginRequest.getUsername());
        loginLog.setCreateTime(new Date());
        loginLog.setIp(ClientIpUtils.getClientIp(httpServletRequest));
        loginLog.setUserAgent(httpServletRequest.getHeader(HttpHeaders.USER_AGENT));
        loginLog.setReferer(httpServletRequest.getHeader(HttpHeaders.REFERER));
        return loginLog;
    }

    private void applyLoginLogPasswordMode(LoginLogModeEnum loginLogMode, LoginLog loginLog, Throwable loginFailure) {
        if (loginLog.getPassword() != null
                && loginLog.getPassword().startsWith(PasswordTransferCryptoService.ENCRYPT_PREFIX)) {
            loginLog.setPassword("******");
            return;
        }
        if (loginLogMode == LoginLogModeEnum.ALL) {
            return;
        }
        if (loginLogMode == LoginLogModeEnum.IGNORE_SUCCESS_PWD) {
            if (!isAccountOrPasswordError(loginFailure)) {
                loginLog.setPassword("******");
            }
            return;
        }
        if (loginLogMode != LoginLogModeEnum.IGNORE_ALL_PWD) {
            // 数据库中的模式值为空或非法时不命中任何已知模式, 必须按最严格模式脱敏, 避免明文密码落库
            log.warn("登录日志模式值缺失或非法, 已按忽略全部密码模式处理, loginLogMode: {}",
                    summarizeLoginLogMode(loginLogMode));
        }
        loginLog.setPassword("******");
    }

    private static String summarizeLoginLogMode(LoginLogModeEnum loginLogMode) {
        String modeValue = LogSanitizer.sanitize(String.valueOf(loginLogMode));
        if (modeValue.length() <= MAX_LOGGED_MODE_LENGTH) {
            return modeValue;
        }
        return modeValue.substring(0, MAX_LOGGED_MODE_LENGTH) + "...";
    }

    /**
     * 判断登录失败是否由账号或密码错误引起，避免验证码等前置校验失败时记录正确密码.
     *
     * @param   loginFailure
     *          登录失败异常，登录成功时为 null
     * @return  是否为账号或密码错误
     */
    private boolean isAccountOrPasswordError(Throwable loginFailure) {
        return loginFailure instanceof BizException bizException
                && ErrorCode.BIZ_LOGIN_ERROR.getCode().equals(bizException.getCode());
    }

    private void recordAuditLog(String username, String msg, String loginMethod) {
        boolean success = DEFAULT_LOGIN_SUCCESS_RESULT.equals(msg);
        AuditLogActionEnum action = success ? AuditLogActionEnum.LOGIN_SUCCESS : AuditLogActionEnum.LOGIN_FAIL;
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("method", loginMethod);
        detail.put("targetUsername", username);
        if (success) {
            auditLogService.getObject().success(action, "USER", null, username, "用户登录成功", detail);
        } else {
            detail.put("message", LogSanitizer.sanitizeAuditMessage(msg));
            auditLogService.getObject().fail(action, "USER", null, username, "用户登录失败", detail);
        }
    }

}