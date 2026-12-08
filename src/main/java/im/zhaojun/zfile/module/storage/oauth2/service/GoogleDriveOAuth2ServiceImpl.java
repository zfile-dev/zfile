package im.zhaojun.zfile.module.storage.oauth2.service;

import cn.hutool.core.codec.Base64;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import jakarta.annotation.Resource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class GoogleDriveOAuth2ServiceImpl implements IOAuth2Service {

    @Resource
    private ZFileProperties zFileProperties;

    public static final String GOOGLE_OAUTH2_URL = "https://accounts.google.com/o/oauth2/token";

    @Override
    public String generateAuthorizationUrl(String clientId, String clientSecret, String redirectUri) {
        if (StringUtils.isAllEmpty(clientId, clientSecret, redirectUri)) {
            clientId = zFileProperties.getGd().getClientId();
            clientSecret = zFileProperties.getGd().getClientSecret();
            redirectUri = zFileProperties.getGd().getRedirectUri();
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("client_id", clientId);
        query.put("response_type", "code");
        query.put("redirect_uri", redirectUri);
        query.put("scope", zFileProperties.getGd().getScope());
        query.put("access_type", "offline");
        query.put("prompt", "consent");
        query.put("state", IOAuth2Service.encodeState(clientId, clientSecret, redirectUri));
        return RestClientSupport.appendQueryParams("https://accounts.google.com/o/oauth2/v2/auth", query);
    }

    @Override
    public OAuth2TokenDTO getTokenByCode(String code, String clientId, String clientSecret, String redirectUri,
                                         ProxyConfig proxyConfig) {
        if (StringUtils.isAllEmpty(clientId, clientSecret, redirectUri)) {
            clientId = zFileProperties.getGd().getClientId();
            clientSecret = zFileProperties.getGd().getClientSecret();
            redirectUri = zFileProperties.getGd().getRedirectUri();
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        String clientCredentials = Base64.encodeUrlSafe(clientId + ":" + clientSecret);
        headers.add("Authorization", "Basic " + clientCredentials);
        MultiValueMap<String, String> requestBody = new LinkedMultiValueMap<>();
        requestBody.add("code", code);
        requestBody.add("grant_type", "authorization_code");
        requestBody.add("redirect_uri", redirectUri);
        requestBody.add("scope", zFileProperties.getGd().getScope());

        // Google 令牌端点可能重定向，请求必须同时应用出站代理并跟随重定向。
        return exchangeToken(clientId, clientSecret, redirectUri, () -> RestClientSupport
                .createHandle(b -> b.proxyConfig(proxyConfig).followRedirects(true))
                .getRestClient()
                .method(HttpMethod.POST)
                .uri(GOOGLE_OAUTH2_URL)
                .headers(h -> h.addAll(headers))
                .body(requestBody)
                .retrieve()
                .toEntity(String.class));
    }

}