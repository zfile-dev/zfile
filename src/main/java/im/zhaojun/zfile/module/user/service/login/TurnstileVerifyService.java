package im.zhaojun.zfile.module.user.service.login;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Cloudflare Turnstile 校验服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class TurnstileVerifyService {

    private static final String TURNSTILE_LOGIN_ACTION = "login";

    @Resource
    private TurnstileClient turnstileClient;

    /**
     * 校验 Turnstile Token。
     *
     * @param   systemConfig
     *          系统配置
     * @param   turnstileToken
     *          前端提交的 Turnstile Token
     * @param   clientIp
     *          客户端 IP
     */
    public void verify(SystemConfigDTO systemConfig, String turnstileToken, String clientIp) {
        verify(systemConfig.getLoginTurnstileSiteKey(), systemConfig.getLoginTurnstileSecretKey(),
                turnstileToken, clientIp, TURNSTILE_LOGIN_ACTION);
    }

    /**
     * 保存 Turnstile 配置前，用待保存的 Site Key、Secret Key 校验管理员在配置页取得的 Token，确认新配置可用。
     * 待保存配置未启用，或当前配置已启用且 Site Key、Secret Key 均未变化时不校验。
     * 远程校验未通过时抛出 {@link ErrorCode#BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED} 并保留原异常，其他异常原样抛出。
     *
     * @param   current
     *          当前保存的配置
     * @param   updated
     *          待保存的配置
     * @param   turnstileToken
     *          管理员在配置页取得的 Turnstile Token
     * @param   clientIp
     *          管理员客户端 IP
     * @param   expectedAction
     *          预期业务场景
     */
    public void verifyConfigIfChanged(TurnstileConfig current, TurnstileConfig updated, String turnstileToken,
                                      String clientIp, String expectedAction) {
        if (!updated.enabled() || updated.equals(current)) {
            return;
        }
        verify(updated.siteKey(), updated.secretKey(), turnstileToken, clientIp, expectedAction, true);
    }

    public record TurnstileConfig(boolean enabled, String siteKey, String secretKey) {
    }

    /**
     * 校验指定业务场景的 Turnstile Token。Token 未通过校验时抛出 {@link ErrorCode#BIZ_TURNSTILE_VERIFY_FAILED}；
     * 校验服务请求失败或无响应时抛出 {@link SystemException}，这不是访问者的校验失败，调用方不据此累计失败次数。
     *
     * @param   siteKey
     *          Turnstile Site Key
     * @param   secretKey
     *          Turnstile Secret Key
     * @param   turnstileToken
     *          前端提交的 Turnstile Token
     * @param   clientIp
     *          客户端 IP
     * @param   expectedAction
     *          预期业务场景
     */
    public void verify(String siteKey, String secretKey, String turnstileToken,
                       String clientIp, String expectedAction) {
        verify(siteKey, secretKey, turnstileToken, clientIp, expectedAction, false);
    }

    private void verify(String siteKey, String secretKey, String turnstileToken,
                        String clientIp, String expectedAction, boolean configuring) {
        if (StringUtils.isBlank(secretKey) || StringUtils.isBlank(siteKey)) {
            log.error("Turnstile 配置无效，siteKey 或 secretKey 为空");
            throw new BizException(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID);
        }
        if (StringUtils.isBlank(turnstileToken)) {
            log.warn("Turnstile 校验失败，缺少 token，clientIp={}", clientIp);
            throw Failure.INVALID_RESPONSE.exception(configuring, null);
        }

        String body;
        RestClientResponseException badRequest = null;
        try {
            body = turnstileClient.verify(secretKey, turnstileToken, clientIp);
        } catch (RestClientResponseException e) {
            // Siteverify 也会用 HTTP 400 返回校验结果。只识别明确的失败原因，不能据此放行。
            if (e.getStatusCode().value() != 400) {
                log.error("Turnstile 远程校验失败，clientIp={}, status={}", clientIp, e.getStatusCode());
                throw Failure.UNAVAILABLE.exception(configuring, e);
            }
            badRequest = e;
            body = e.getResponseBodyAsString();
        } catch (RestClientException e) {
            log.error("Turnstile 远程校验失败，clientIp={}", clientIp, e);
            throw Failure.UNAVAILABLE.exception(configuring, e);
        }

        JsonNode response;
        try {
            response = JsonUtil.parseNode(body);
        } catch (RuntimeException e) {
            log.error("Turnstile 响应无法解析，clientIp={}", clientIp);
            throw Failure.UNAVAILABLE.exception(configuring, badRequest == null ? e : badRequest);
        }
        if (response == null || !response.path("success").isBoolean()) {
            log.error("Turnstile 返回空响应或缺少校验结果，clientIp={}", clientIp);
            throw Failure.UNAVAILABLE.exception(configuring, badRequest);
        }
        if (!response.path("success").asBoolean()) {
            Failure failure = Failure.fromCodes(response.path("error-codes"));
            if (badRequest != null && failure == Failure.UNSPECIFIED) {
                failure = Failure.UNAVAILABLE;
            }
            if (failure.error == ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE) {
                log.error("Turnstile 远程校验失败，clientIp={}, reason={}", clientIp, failure);
            } else {
                log.warn("Turnstile 校验失败，clientIp={}, reason={}", clientIp, failure);
            }
            throw failure.exception(configuring, badRequest);
        }
        if (badRequest != null) {
            log.error("Turnstile HTTP 状态与校验结果不一致，clientIp={}", clientIp);
            throw Failure.UNAVAILABLE.exception(configuring, badRequest);
        }
        String action = response.path("action").asText("");
        if (StringUtils.isNotBlank(action) && !StringUtils.equals(action, expectedAction)) {
            log.warn("Turnstile 验证场景不匹配，clientIp={}, expectedAction={}", clientIp, expectedAction);
            throw Failure.ACTION_MISMATCH.exception(configuring, null);
        }
        log.debug("Turnstile 校验通过，clientIp={}, action={}", clientIp, expectedAction);
    }

    private enum Failure {

        INVALID_SECRET(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID, "Turnstile Secret Key 无效或已过期，请重新填写当前站点的 Secret Key 后保存"),
        MISSING_SECRET(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID, "缺少 Secret Key，请填写当前 Turnstile 站点的 Secret Key 后保存"),
        INVALID_RESPONSE(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED, "验证结果无效，请重新完成人机验证后保存"),
        EXPIRED_RESPONSE(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED, "验证结果已过期或已使用，请重新完成人机验证后保存"),
        ACTION_MISMATCH(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED, "Turnstile 验证场景不匹配，请刷新设置页面后重新验证"),
        UNSPECIFIED(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED, ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED.getMessage()),
        BAD_REQUEST(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE, "Cloudflare 无法识别校验请求，请重试。若持续失败，请查看 ZFile 日志"),
        INTERNAL_ERROR(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE, "Cloudflare 校验服务内部错误，请稍后重试"),
        UNAVAILABLE(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE, "Turnstile 校验服务暂时不可用，请稍后重试。若持续失败，请检查服务器网络和 ZFile 日志");

        private final ErrorCode error;

        private final String adminMessage;

        Failure(ErrorCode error, String adminMessage) {
            this.error = error;
            this.adminMessage = adminMessage;
        }

        private RuntimeException exception(boolean configuring, Throwable cause) {
            if (error == ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE) {
                return configuring
                        ? new SystemException(error.getCode(), adminMessage, cause)
                        : new SystemException(error, cause);
            }
            BizException failure = new BizException(error, cause);
            return configuring
                    ? new BizException(ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED, adminMessage, failure)
                    : failure;
        }

        private static Failure fromCodes(JsonNode codes) {
            if (codes.isMissingNode() || (codes.isArray() && codes.isEmpty())) {
                return UNSPECIFIED;
            }
            if (!codes.isArray()) {
                return UNAVAILABLE;
            }
            Failure failure = UNAVAILABLE;
            for (JsonNode code : codes) {
                switch (code.asText("")) {
                    case "invalid-input-secret" -> {
                        return INVALID_SECRET;
                    }
                    case "missing-input-secret" -> {
                        return MISSING_SECRET;
                    }
                    case "timeout-or-duplicate" -> failure = EXPIRED_RESPONSE;
                    case "invalid-input-response", "missing-input-response" -> failure = INVALID_RESPONSE;
                    case "internal-error" -> failure = INTERNAL_ERROR;
                    case "bad-request" -> failure = BAD_REQUEST;
                }
            }
            return failure;
        }

    }

}