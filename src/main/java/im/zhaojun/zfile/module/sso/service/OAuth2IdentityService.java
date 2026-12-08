package im.zhaojun.zfile.module.sso.service;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.identity.SsoTokenResponse;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * OAuth2 兼容模式外部身份认证服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OAuth2IdentityService implements ExternalIdentityService {

    private final SsoTokenExchangeService tokenExchangeService;

    private final SsoOAuthClient ssoOAuthClient;

    private final ExternalIdentityFieldExtractor fieldExtractor;

    /**
     * 返回 OAuth2 兼容协议类型。
     *
     * @return  OAuth2 协议类型
     */
    @Override
    public SsoProtocolType protocolType() {
        return SsoProtocolType.OAUTH2;
    }

    @Override
    public SsoTestResult authenticateDebug(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        AuthResult result = authenticateWithRaw(config, transaction, code, redirectUri);
        return new SsoTestResult(result.identity(), result.userInfo(), Map.of("userinfo", result.userInfo()));
    }

    private AuthResult authenticateWithRaw(SsoConfig config, SsoAuthorizationTransaction transaction,
                                           String code, String redirectUri) {
        SsoTokenResponse token = tokenExchangeService.exchange(config, transaction, code, redirectUri);
        ResponseEntity<String> response;
        try {
            response = ssoOAuthClient.requestUserInfo(config.getUserInfoUrl(), token.accessToken());
        } catch (RestClientResponseException e) {
            throw userInfoRequestFailed(config, e.getStatusCode().value(), e.getResponseBodyAsString(), e);
        }
        String body = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw userInfoRequestFailed(config, response.getStatusCode().value(), body, null);
        }
        JsonNode userInfo;
        try {
            userInfo = JsonUtil.parseNode(body);
        } catch (RuntimeException e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "解析第三方用户信息失败, 请检查配置", e);
        }
        String subject = fieldExtractor.subject(userInfo, config.getSubjectField());
        ExternalIdentity identity = new ExternalIdentity(
                config.getId(),
                config.getProvider(),
                protocolType(),
                null,
                subject,
                fieldExtractor.display(userInfo, config.getUsernameField()),
                fieldExtractor.display(userInfo, config.getEmailField()),
                fieldExtractor.display(userInfo, config.getDisplayNameField()),
                fieldExtractor.avatar(userInfo, config.getAvatarField())
        );
        return new AuthResult(identity, userInfo);
    }

    private ErrorPageBizException userInfoRequestFailed(SsoConfig config, int status, String body, Throwable cause) {
        log.warn("OAuth2 UserInfo 请求失败, provider: {}, status: {}, responseLength: {}",
                config.getProvider(), status, body == null ? 0 : body.length());
        return new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "从单点登录服务商获取用户信息失败: " + status + ", 请检查配置", cause);
    }

    private record AuthResult(ExternalIdentity identity, JsonNode userInfo) {
    }

}