package im.zhaojun.zfile.module.storage.oauth2.service;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import im.zhaojun.zfile.module.storage.model.enums.MicrosoftCloudEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
public abstract class AbstractMicrosoftOAuth2Service implements IOAuth2Service {

    @Resource
    private ZFileProperties zFileProperties;

    @Override
    public String generateAuthorizationUrl(String clientId, String clientSecret, String redirectUri) {
        MicrosoftCloudEnum cloud = getCloud();
        clientId = cloud.resolveOAuth2Value(zFileProperties, clientId, ZFileProperties.OAuth2Properties::getClientId);
        clientSecret = cloud.resolveOAuth2Value(zFileProperties, clientSecret, ZFileProperties.OAuth2Properties::getClientSecret);
        redirectUri = cloud.resolveOAuth2Value(zFileProperties, redirectUri, ZFileProperties.OAuth2Properties::getRedirectUri);

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("client_id", clientId);
        query.put("response_type", "code");
        query.put("redirect_uri", redirectUri);
        query.put("scope", scope());
        query.put("state", IOAuth2Service.encodeState(clientId, clientSecret, redirectUri));
        return RestClientSupport.appendQueryParams(cloud.getAuthorizeUrl(), query);
    }

    @Override
    public OAuth2TokenDTO getTokenByCode(String code, String clientId, String clientSecret, String redirectUri,
                                         ProxyConfig proxyConfig) {
        MicrosoftCloudEnum cloud = getCloud();
        clientId = cloud.resolveOAuth2Value(zFileProperties, clientId, ZFileProperties.OAuth2Properties::getClientId);
        clientSecret = cloud.resolveOAuth2Value(zFileProperties, clientSecret, ZFileProperties.OAuth2Properties::getClientSecret);
        redirectUri = cloud.resolveOAuth2Value(zFileProperties, redirectUri, ZFileProperties.OAuth2Properties::getRedirectUri);
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("redirect_uri", redirectUri);
        form.put("client_secret", clientSecret);
        form.put("code", code);
        form.put("scope", scope());
        form.put("grant_type", "authorization_code");


        if (log.isDebugEnabled()) {
            log.debug("根据授权回调 code 获取令牌, 请求参数: [{}]",
                    LogSanitizer.sanitize(RestClientSupport.toQueryParams(form)));
        }

        String tokenUrl = cloud.getTokenUrl();
        RestClientHandle restClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        return exchangeToken(clientId, clientSecret, redirectUri, () -> restClientHandle.getRestClient()
                .post()
                .uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(form))
                .retrieve()
                .toEntity(String.class));
    }

    /**
     * 授权所在的微软云区域，决定登录端点和全局 OAuth2 应用配置。
     *
     * @return  微软云区域
     */
    protected abstract MicrosoftCloudEnum getCloud();

    private String scope() {
        return getCloud().getOAuth2Properties(zFileProperties).getScope();
    }

}