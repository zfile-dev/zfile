package im.zhaojun.zfile.module.sso.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.LinkedHashMap;

/**
 * 企业微信自建应用网页授权身份服务。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WeComIdentityService implements ExternalIdentityService {

    static final String AUTHORIZE_URL = "https://open.work.weixin.qq.com/wwopen/sso/qrConnect";

    private final WeComAccessTokenService accessTokenService;

    private final ExternalIdentityFieldExtractor fieldExtractor;

    @Override
    public SsoProtocolType protocolType() {
        return SsoProtocolType.WEWORK;
    }

    @Override
    public SsoTestResult authenticateDebug(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        AuthResult result = authenticateWithRaw(config, code);
        return new SsoTestResult(result.identity(), result.userInfo(), result.rawResponses());
    }

    private AuthResult authenticateWithRaw(SsoConfig config, String code) {
        String accessToken = accessTokenService.get(config);
        JsonNode userInfo = getJson(WeComAccessTokenService.API_BASE + "/cgi-bin/auth/getuserinfo",
                Map.of("access_token", accessToken, "code", code));
        JsonNode basicResponse = userInfo;
        String userId = text(userInfo, "UserId");
        if (StringUtils.isBlank(userId)) {
            userId = text(userInfo, "userid");
        }
        if (StringUtils.isBlank(userId)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        JsonNode memberResponse = getJson(WeComAccessTokenService.API_BASE + "/cgi-bin/user/get",
                Map.of("access_token", accessToken, "userid", userId));
        userInfo = merge(userInfo, memberResponse);
        ExternalIdentity identity = new ExternalIdentity(config.getId(), config.getProvider(), protocolType(),
                config.getWeworkCorpId(), userId,
                fieldExtractor.display(userInfo, config.getUsernameField()),
                fieldExtractor.display(userInfo, config.getEmailField()),
                fieldExtractor.display(userInfo, config.getDisplayNameField()),
                fieldExtractor.avatar(userInfo, config.getAvatarField()));
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("getuserinfo", sanitize(basicResponse));
        raw.put("getMember", sanitize(memberResponse));
        return new AuthResult(identity, userInfo, raw);
    }

    private JsonNode sanitize(JsonNode node) {
        ObjectNode copy = (ObjectNode) node.deepCopy();
        copy.remove("access_token");
        copy.remove("corpsecret");
        return copy;
    }

    private record AuthResult(ExternalIdentity identity, JsonNode userInfo,
                              Map<String, Object> rawResponses) {
    }

    private JsonNode getJson(String url, Map<String, String> params) {
        ResponseEntity<String> response;
        try {
            response = RestClientSupport.createHandle().getRestClient().get()
                    .uri(RestClientSupport.toUri(url, params))
                    .retrieve().toEntity(String.class);
        } catch (RestClientResponseException e) {
            throw httpRequestFailed(e.getStatusCode().value(), e.getResponseBodyAsString(), e);
        }
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw httpRequestFailed(response.getStatusCode().value(), response.getBody(), null);
        }
        JsonNode node;
        try {
            node = JsonUtil.parseNode(response.getBody());
        } catch (RuntimeException e) {
            throw identityError("响应格式无效", e);
        }
        if (node.path("errcode").asInt(0) != 0) {
            int errorCode = node.path("errcode").asInt();
            String errorMessage = node.path("errmsg").asText("");
            log.warn("企业微信身份接口返回错误, errcode: {}, errmsg: {}", errorCode, errorMessage);
            throw identityError(errorCode + (errorMessage.isBlank() ? "" : ": " + errorMessage));
        }
        return node;
    }

    private JsonNode merge(JsonNode base, JsonNode detail) {
        ObjectNode merged = (ObjectNode) base.deepCopy();
        detail.properties().forEach(entry -> merged.set(entry.getKey(), entry.getValue()));
        return merged;
    }

    private String text(JsonNode node, String field) {
        return node.hasNonNull(field) && node.get(field).isValueNode() ? node.get(field).asText() : null;
    }

    private ErrorPageBizException httpRequestFailed(int status, String body, Throwable cause) {
        log.warn("企业微信身份接口请求失败, status: {}, responseLength: {}", status, body == null ? 0 : body.length());
        return identityError("HTTP " + status, cause);
    }

    private ErrorPageBizException identityError(String detail) {
        return identityError(detail, null);
    }

    private ErrorPageBizException identityError(String detail, Throwable cause) {
        return new ErrorPageBizException(ErrorCode.SYSTEM_ERROR,
                "企业微信认证失败（" + detail + "），请检查企业微信应用配置", cause);
    }

}