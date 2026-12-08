package im.zhaojun.zfile.module.user.service.login;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyStateResult;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import org.apache.commons.lang3.BooleanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 登录安全状态服务，负责登录失败计数、验证码触发与 IP 锁定状态管理。
 */
@Service
@RequiredArgsConstructor
public class LoginSecurityStateService {

    private static final TimedCache<String, Integer> CAPTCHA_FAIL_COUNT_CACHE = CacheUtil.newTimedCache(1000);

    private static final TimedCache<String, Integer> IP_LOCK_FAIL_COUNT_CACHE = CacheUtil.newTimedCache(1000);

    private static final TimedCache<String, Long> IP_LOCK_CACHE = CacheUtil.newTimedCache(1000);

    private static final Object LOGIN_STATE_LOCK = new Object();

    private static final String CAPTCHA_FAIL_KEY_PREFIX = "login_captcha_fail_";

    private static final String IP_LOCK_FAIL_KEY_PREFIX = "login_ip_fail_";

    private static final String IP_LOCK_KEY_PREFIX = "login_ip_lock_";

    private final SystemConfigService systemConfigService;

    private final UserQueryService userQueryService;

    private final User2FAService user2FAService;

    public LoginVerifyStateResult buildVerifyState(String username) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String clientIp = getCurrentClientIp();
        long retryAfterSeconds = getRetryAfterSeconds(systemConfig, clientIp);

        LoginVerifyStateResult result = new LoginVerifyStateResult();
        result.setRequireImageCaptcha(isImageCaptchaRequired(systemConfig, clientIp));
        result.setRequireTwoFactor(isTwoFactorRequired(systemConfig, username));
        result.setRequireTurnstile(isTurnstileRequired(systemConfig));
        result.setTurnstileSiteKey(isTurnstileRequired(systemConfig) ? systemConfig.getLoginTurnstileSiteKey() : null);
        result.setIpLocked(retryAfterSeconds > 0);
        result.setRetryAfterSeconds(retryAfterSeconds);
        return result;
    }

    public void checkLoginAllowed() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        long retryAfterSeconds = getRetryAfterSeconds(systemConfig, getCurrentClientIp());
        if (retryAfterSeconds > 0) {
            throw new BizException(ErrorCode.BIZ_LOGIN_IP_LOCKED);
        }
    }

    public void onLoginSuccess() {
        String clientIp = getCurrentClientIp();
        synchronized (LOGIN_STATE_LOCK) {
            CAPTCHA_FAIL_COUNT_CACHE.remove(buildCaptchaFailKey(clientIp));
            IP_LOCK_FAIL_COUNT_CACHE.remove(buildIpLockFailKey(clientIp));
            IP_LOCK_CACHE.remove(buildIpLockKey(clientIp));
        }
    }

    public void onLoginFailure() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String clientIp = getCurrentClientIp();

        synchronized (LOGIN_STATE_LOCK) {
            if (systemConfig.getLoginCaptchaMode() == LoginCaptchaModeEnum.AFTER_FAILURES) {
                incrementFailureCount(
                        CAPTCHA_FAIL_COUNT_CACHE,
                        buildCaptchaFailKey(clientIp),
                        systemConfig.getLoginCaptchaResetWindowMinutes()
                );
            }

            if (BooleanUtils.isTrue(systemConfig.getLoginIpLockEnabled())) {
                int failCount = incrementFailureCount(
                        IP_LOCK_FAIL_COUNT_CACHE,
                        buildIpLockFailKey(clientIp),
                        systemConfig.getLoginIpFailWindowMinutes()
                );
                if (failCount >= systemConfig.getLoginIpFailThreshold()) {
                    long lockUntil = System.currentTimeMillis()
                            + TimeUnit.MINUTES.toMillis(systemConfig.getLoginIpLockMinutes());
                    IP_LOCK_CACHE.put(
                            buildIpLockKey(clientIp),
                            lockUntil,
                            TimeUnit.MINUTES.toMillis(systemConfig.getLoginIpLockMinutes())
                    );
                }
            }
        }
    }

    public boolean isImageCaptchaRequired(SystemConfigDTO systemConfig, String clientIp) {
        LoginCaptchaModeEnum captchaMode = systemConfig.getLoginCaptchaMode();
        if (captchaMode == LoginCaptchaModeEnum.ALWAYS) {
            return true;
        }
        if (captchaMode == LoginCaptchaModeEnum.AFTER_FAILURES) {
            return getFailureCount(CAPTCHA_FAIL_COUNT_CACHE, buildCaptchaFailKey(clientIp)) >= systemConfig.getLoginCaptchaFailThreshold();
        }
        return false;
    }

    public boolean isTwoFactorRequired(SystemConfigDTO systemConfig, String username) {
        if (!BooleanUtils.isTrue(systemConfig.getTwoFactorEnable()) || StringUtils.isBlank(username)) {
            return false;
        }
        Integer userId = userQueryService.getIdByUsername(username);
        return userId != null && user2FAService.isEnabled(userId);
    }

    /**
     * 判断当前系统是否要求登录时进行 Turnstile 校验。
     *
     * @param   systemConfig
     *          系统配置
     * @return  是否要求 Turnstile 校验
     */
    public boolean isTurnstileRequired(SystemConfigDTO systemConfig) {
        return BooleanUtils.isTrue(systemConfig.getLoginTurnstileEnable())
                && StringUtils.isNotBlank(systemConfig.getLoginTurnstileSiteKey());
    }

    public long getRetryAfterSeconds(SystemConfigDTO systemConfig, String clientIp) {
        if (!BooleanUtils.isTrue(systemConfig.getLoginIpLockEnabled())) {
            return 0L;
        }
        synchronized (LOGIN_STATE_LOCK) {
            Long lockUntil = IP_LOCK_CACHE.get(buildIpLockKey(clientIp), false);
            if (lockUntil == null) {
                return 0L;
            }
            long remainMillis = lockUntil - System.currentTimeMillis();
            if (remainMillis <= 0) {
                IP_LOCK_CACHE.remove(buildIpLockKey(clientIp));
                return 0L;
            }
            return Math.max(1L, (remainMillis + 999L) / 1000L);
        }
    }

    public String getCurrentClientIp() {
        return ClientIpUtils.getRequiredClientIp();
    }

    private int incrementFailureCount(TimedCache<String, Integer> cache, String key, Integer windowMinutes) {
        long ttl = TimeUnit.MINUTES.toMillis(Math.max(1, windowMinutes == null ? 1 : windowMinutes));
        Integer currentValue = cache.get(key, false);
        int nextValue = currentValue == null ? 1 : currentValue + 1;
        cache.put(key, nextValue, ttl);
        return nextValue;
    }

    private int getFailureCount(TimedCache<String, Integer> cache, String key) {
        synchronized (LOGIN_STATE_LOCK) {
            Integer currentValue = cache.get(key, false);
            return currentValue == null ? 0 : currentValue;
        }
    }

    private String buildCaptchaFailKey(String clientIp) {
        return CAPTCHA_FAIL_KEY_PREFIX + clientIp;
    }

    private String buildIpLockFailKey(String clientIp) {
        return IP_LOCK_FAIL_KEY_PREFIX + clientIp;
    }

    private String buildIpLockKey(String clientIp) {
        return IP_LOCK_KEY_PREFIX + clientIp;
    }

}