package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cloudflare Turnstile 默认 HTTP 客户端。
 *
 * @author zhaojun
 */
@Service
public class CloudflareTurnstileClient implements TurnstileClient {

    private static final String TURNSTILE_SITEVERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    @Override
    public String verify(String secretKey, String turnstileToken, String clientIp) {
        Map<String, Object> formData = new LinkedHashMap<>();
        formData.put("secret", secretKey);
        formData.put("response", turnstileToken);
        formData.put("remoteip", clientIp);

        RestClientHandle restClientHandle = RestClientSupport.createHandle();
        return restClientHandle.getRestClient()
                .post()
                .uri(TURNSTILE_SITEVERIFY_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(formData))
                .retrieve()
                .body(String.class);
    }

}