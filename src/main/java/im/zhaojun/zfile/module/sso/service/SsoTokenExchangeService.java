package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.identity.SsoTokenResponse;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OAuth/OIDC 授权码交换服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SsoTokenExchangeService {

    private final SsoOAuthClient ssoOAuthClient;

    /**
     * 使用授权码和 PKCE verifier 换取 Token。
     *
     * @param   config
     *          SSO 配置
     * @param   transaction
     *          已消费的授权事务
     * @param   code
     *          授权码
     * @param   redirectUri
     *          回调地址
     * @return  必要 Token 字段
     */
    public SsoTokenResponse exchange(SsoConfig config, SsoAuthorizationTransaction transaction,
                                     String code, String redirectUri) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("code", code);
        params.put("client_id", config.getClientId());
        params.put("client_secret", config.getClientSecret());
        params.put("redirect_uri", redirectUri);
        params.put("grant_type", "authorization_code");
        params.put("code_verifier", transaction.codeVerifier());

        ResponseEntity<String> response;
        try {
            response = ssoOAuthClient.requestToken(config.getTokenUrl(), params);
        } catch (RestClientResponseException e) {
            throw tokenRequestFailed(config, e.getStatusCode().value(), e.getResponseBodyAsString(), e);
        }
        String body = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw tokenRequestFailed(config, response.getStatusCode().value(), body, null);
        }

        JsonNode node;
        try {
            node = JsonUtil.parseNode(body);
        } catch (RuntimeException e) {
            log.warn("SSO Token 响应无法解析, provider: {}, responseLength: {}",
                    config.getProvider(), body == null ? 0 : body.length(), e);
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "解析 Token 响应失败, 请检查配置", e);
        }
        String tokenType = text(node, "token_type");
        String accessToken = text(node, "access_token");
        if (!"bearer".equalsIgnoreCase(tokenType) || StrUtil.isBlank(accessToken)) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "Token 响应缺少有效的 Bearer Access Token, 请检查配置");
        }
        return new SsoTokenResponse(accessToken, text(node, "id_token"));
    }

    private ErrorPageBizException tokenRequestFailed(SsoConfig config, int status, String body, Throwable cause) {
        log.warn("SSO Token 交换失败, provider: {}, status: {}, responseLength: {}",
                config.getProvider(), status, body == null ? 0 : body.length());
        return new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "单点登录失败: " + status + ", 请检查配置", cause);
    }

    private String text(JsonNode node, String fieldName) {
        if (node == null || !node.hasNonNull(fieldName) || !node.get(fieldName).isValueNode()) {
            return null;
        }
        return node.get(fieldName).asText();
    }

}