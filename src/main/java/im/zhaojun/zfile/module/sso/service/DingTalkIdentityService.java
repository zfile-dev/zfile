package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 钉钉的用户凭证接口要求 JSON 和专用请求头，不能复用 OAuth2 表单交换。
 */
@Service
public class DingTalkIdentityService implements ExternalIdentityService {

    static final String AUTHORIZE_URL = "https://login.dingtalk.com/oauth2/auth";

    static final String TOKEN_URL = "https://api.dingtalk.com/v1.0/oauth2/userAccessToken";

    static final String USER_INFO_URL = "https://api.dingtalk.com/v1.0/contact/users/me";

    static final String SCOPE = "openid";

    private final ExternalIdentityFieldExtractor fieldExtractor;

    private final Supplier<RestClient> clientSupplier;

    @Autowired
    public DingTalkIdentityService(ExternalIdentityFieldExtractor fieldExtractor) {
        this(fieldExtractor, () -> RestClientSupport.createHandle(builder -> builder.followRedirects(false))
                .getRestClient());
    }

    DingTalkIdentityService(ExternalIdentityFieldExtractor fieldExtractor, Supplier<RestClient> clientSupplier) {
        this.fieldExtractor = fieldExtractor;
        this.clientSupplier = clientSupplier;
    }

    @Override
    public SsoProtocolType protocolType() {
        return SsoProtocolType.DINGTALK;
    }

    @Override
    public SsoTestResult authenticateDebug(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        RestClient client = clientSupplier.get();
        JsonNode token = request(client.post().uri(TOKEN_URL).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("clientId", config.getClientId(), "clientSecret", config.getClientSecret(),
                        "code", code, "grantType", "authorization_code")), "获取钉钉用户凭证");
        JsonNode accessToken = token.get("accessToken");
        if (accessToken == null || !accessToken.isTextual() || StringUtils.isBlank(accessToken.asText())) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "钉钉未返回有效的用户凭证，请检查应用配置");
        }
        JsonNode profile = request(client.get().uri(USER_INFO_URL)
                .header("x-acs-dingtalk-access-token", accessToken.asText()), "获取钉钉用户信息");
        if (!profile.path("unionId").isTextual()) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        ExternalIdentity identity = new ExternalIdentity(config.getId(), config.getProvider(), protocolType(),
                null, fieldExtractor.subject(profile, "unionId"),
                fieldExtractor.display(profile, config.getUsernameField()),
                fieldExtractor.display(profile, config.getEmailField()),
                fieldExtractor.display(profile, config.getDisplayNameField()));
        return new SsoTestResult(identity, profile, Map.of("userinfo", profile));
    }

    private JsonNode request(RestClient.RequestHeadersSpec<?> request, String action) {
        ResponseEntity<String> response;
        try {
            response = request.retrieve().toEntity(String.class);
        } catch (RestClientResponseException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, action + "失败，HTTP " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, action + "失败，请检查网络连接", e);
        }
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, action + "失败，HTTP " + response.getStatusCode().value());
        }
        try {
            JsonNode result = JsonUtil.parseNode(response.getBody());
            if (result != null && result.isObject()) {
                return result;
            }
        } catch (RuntimeException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, action + "失败，响应格式错误", e);
        }
        throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, action + "失败，响应格式错误");
    }

}