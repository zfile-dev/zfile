package im.zhaojun.zfile.module.user.service.login;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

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
        try {
            verify(updated.siteKey(), updated.secretKey(), turnstileToken, clientIp, expectedAction);
        } catch (BizException e) {
            if (ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED.getCode().equals(e.getCode())) {
                throw new BizException(ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED, e);
            }
            throw e;
        }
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
        if (StringUtils.isBlank(secretKey) || StringUtils.isBlank(siteKey)) {
            log.error("Turnstile 配置无效，siteKey 或 secretKey 为空");
            throw new BizException(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID);
        }
        if (StringUtils.isBlank(turnstileToken)) {
            log.warn("Turnstile 校验失败，缺少 token，clientIp={}", clientIp);
            throw new BizException(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED);
        }

        String responseBody;
        try {
            responseBody = turnstileClient.verify(secretKey, turnstileToken, clientIp);
        } catch (RestClientException e) {
            log.error("Turnstile 远程校验失败，clientIp={}", clientIp, e);
            throw new SystemException(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE, e);
        }

        JsonNode responseNode = JsonUtil.parseNode(responseBody);
        if (responseNode == null) {
            log.error("Turnstile 返回空响应，clientIp={}", clientIp);
            throw new SystemException(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE);
        }

        boolean success = responseNode.path("success").asBoolean(false);
        String action = responseNode.path("action").asText("");
        if (!success || (StringUtils.isNotBlank(action) && !StringUtils.equals(action, expectedAction))) {
            log.warn("Turnstile 校验失败，clientIp={}, action={}, errorCodes={}, token={}",
                    clientIp,
                    action,
                    responseNode.path("error-codes"),
                    LogSanitizer.maskToken(turnstileToken));
            throw new BizException(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED);
        }

        if (log.isDebugEnabled()) {
            log.debug("Turnstile 校验通过，clientIp={}, action={}, hostname={}, token={}",
                    clientIp,
                    action,
                    responseNode.path("hostname").asText(""),
                    LogSanitizer.maskToken(turnstileToken));
        }
    }

}