package im.zhaojun.zfile.module.sso.service;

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
        String key = config.getWeworkCorpId() + ":" + config.getWeworkAgentId();
        Token cached = tokens.get(key);
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
            return cached.value();
        }
        URI url = RestClientSupport.toUri(API_BASE + "/cgi-bin/gettoken",
                Map.of("corpid", config.getWeworkCorpId(), "corpsecret", config.getWeworkCorpSecret()));
        ResponseEntity<String> response;
        try {
            response = RestClientSupport.createHandle().getRestClient().get()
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
        String token = node.path("access_token").asText(null);
        long expiresIn = node.path("expires_in").asLong(0);
        if (!response.getStatusCode().is2xxSuccessful() || node.path("errcode").asInt(0) != 0
                || token == null || expiresIn <= 0) {
            log.warn("企业微信 access_token 获取失败, status: {}, errcode: {}, errmsg: {}",
                    response.getStatusCode().value(), node.path("errcode").asInt(), node.path("errmsg").asText(""));
            String errorMessage = node.path("errmsg").asText("");
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR,
                    "企业微信 access_token 获取失败（" + node.path("errcode").asInt()
                            + (errorMessage.isBlank() ? "" : ": " + errorMessage) + "）");
        }
        tokens.put(key, new Token(token, Instant.now().plusSeconds(expiresIn)));
        return token;
    }

    private record Token(String value, Instant expiresAt) {
    }

}