package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.response.OidcDiscoveryResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

/**
 * OIDC Discovery 文档读取服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OidcDiscoveryService {

    private final SsoOAuthClient ssoOAuthClient;

    /**
     * 读取并校验 OIDC Discovery 文档。
     *
     * <p>网络与上游错误对外返回统一的失败提示，原始响应体与连接错误详情记录到日志。</p>
     *
     * @param   discoveryUrl
     *          Discovery 地址
     * @return  必要端点
     */
    public OidcDiscoveryResponse discover(String discoveryUrl) {
        ResponseEntity<String> response;
        try {
            response = ssoOAuthClient.requestDocument(discoveryUrl);
        } catch (BizException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.warn("OIDC Discovery 文档获取失败, status: {}, body: {}",
                    e.getStatusCode().value(), LogSanitizer.summarize(e.getResponseBodyAsString()));
            throw discoveryFailed(e);
        } catch (RuntimeException e) {
            log.warn("OIDC Discovery 文档获取失败, reason: {}", LogSanitizer.sanitize(e.getMessage()));
            throw discoveryFailed(e);
        }
        // 响应体为空视为 Discovery 失败
        if (StrUtil.isBlank(response.getBody())) {
            throw discoveryFailed(null);
        }
        JsonNode node;
        try {
            node = JsonUtil.parseNode(response.getBody());
        } catch (RuntimeException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "OIDC Discovery 文档格式无效", e);
        }
        String issuer = requiredText(node, "issuer");
        String authUrl = requiredText(node, "authorization_endpoint");
        String tokenUrl = requiredText(node, "token_endpoint");
        String jwksUrl = requiredText(node, "jwks_uri");
        String userInfoUrl = optionalText(node, "userinfo_endpoint");
        return new OidcDiscoveryResponse(issuer, authUrl, tokenUrl, userInfoUrl, jwksUrl);
    }

    private BizException discoveryFailed(Throwable cause) {
        return new BizException(ErrorCode.SYSTEM_ERROR, "OIDC Discovery 文档获取失败", cause);
    }

    private String requiredText(JsonNode node, String field) {
        String value = optionalText(node, field);
        if (StrUtil.isBlank(value)) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "OIDC Discovery 文档缺少字段: " + field);
        }
        return value;
    }

    private String optionalText(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field) || !node.get(field).isTextual()) {
            return null;
        }
        return node.get(field).asText();
    }

}