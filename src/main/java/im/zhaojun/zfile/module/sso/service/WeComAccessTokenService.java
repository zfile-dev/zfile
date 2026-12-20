package im.zhaojun.zfile.module.sso.service;

import cn.hutool.crypto.SecureUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 企业微信自建应用 access_token 缓存。
 */
@Service
@Slf4j
public class WeComAccessTokenService {

    static final String API_BASE = "https://qyapi.weixin.qq.com";

    private final Map<String, Token> tokens = new ConcurrentHashMap<>();

    public synchronized String get(SsoConfig config) {
        String key = tokenKey(config);
        Token cached = tokens.get(key);
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
            return cached.value();
        }
        return fetch(config, key);
    }

    /** 管理员手动检测应用凭据时向服务商重新验证，避免命中旧令牌。 */
    public synchronized void verifyCredentials(SsoConfig config) {
        fetch(config, tokenKey(config));
    }

    private String tokenKey(SsoConfig config) {
        return config.getWeworkCorpId() + ":" + config.getWeworkAgentId()
                + ":" + SecureUtil.sha256(config.getWeworkCorpSecret());
    }

    private String fetch(SsoConfig config, String key) {
        URI url = RestClientSupport.toUri(API_BASE + "/cgi-bin/gettoken",
                Map.of("corpid", config.getWeworkCorpId(), "corpsecret", config.getWeworkCorpSecret()));
        ResponseEntity<String> response;
        try {
            response = RestClientSupport.createHandle(builder -> builder.followRedirects(false)).getRestClient().get()
                    .uri(url).retrieve().toEntity(String.class);
        } catch (RestClientResponseException e) {
            log.warn("企业微信 access_token 请求失败, status: {}", e.getStatusCode().value());
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR,
                    "企业微信 access_token 获取失败（HTTP " + e.getStatusCode().value() + "）", e);
        }
        JsonNode node;
        try {
            node = JsonUtil.parseNode(response.getBody());
        } catch (RuntimeException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "企业微信 access_token 响应格式无效", e);
        }
        String token = node == null ? null : node.path("access_token").asText(null);
        long expiresIn = node == null ? 0 : node.path("expires_in").asLong(0);
        if (node == null || !response.getStatusCode().is2xxSuccessful() || node.path("errcode").asInt(0) != 0
                || token == null || token.isBlank() || expiresIn <= 0) {
            int errorCode = node == null ? -1 : node.path("errcode").asInt(-1);
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR,
                    "企业微信获取应用凭证失败（错误码 " + errorCode + "），请检查应用凭据和可信 IP");
        }
        tokens.put(key, new Token(token, Instant.now().plusSeconds(expiresIn)));
        return token;
    }

    private record Token(String value, Instant expiresAt) {
    }

}