package im.zhaojun.zfile.module.storage.oauth2.service;

import cn.hutool.core.codec.Base64;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.Supplier;

public interface IOAuth2Service {

    /**
     * 访问令牌字段名称
     */
    String ACCESS_TOKEN_FIELD_NAME = "access_token";

    /**
     * 刷新令牌字段名称
     */
    String REFRESH_TOKEN_FIELD_NAME = "refresh_token";

    /**
     * 过期时间字段名称
     */
    String EXPIRES_IN_FIELD_NAME = "expires_in";


    String generateAuthorizationUrl(String clientId, String clientSecret, String redirectUri);

    /**
     * 用授权 code 换取 OAuth2 令牌.
     *
     * @param   code
     *          授权码
     * @param   clientId
     *          应用 clientId
     * @param   clientSecret
     *          应用 clientSecret
     * @param   redirectUri
     *          回调地址, 需与授权时一致
     * @param   proxyConfig
     *          换取令牌请求使用的网络出站代理配置, 不使用代理时传 {@link ProxyConfig#disabled()}
     * @return  令牌结果
     */
    OAuth2TokenDTO getTokenByCode(String code, String clientId, String clientSecret, String redirectUri,
                                  ProxyConfig proxyConfig);

    /**
     * 生成授权请求的 state：clientId、clientSecret、redirectUri 以 {@code ::} 拼接后做 URL 安全的 Base64 编码，
     * 授权服务器回调时原样带回，用于还原换取令牌所需的应用参数。
     *
     * @param   clientId
     *          应用 clientId
     * @param   clientSecret
     *          应用 clientSecret
     * @param   redirectUri
     *          回调地址
     * @return  state 参数值
     */
    static String encodeState(String clientId, String clientSecret, String redirectUri) {
        return Base64.encodeUrlSafe(StringUtils.join("::", clientId, clientSecret, redirectUri));
    }

    /**
     * 处理授权服务器的回调：从 {@link #encodeState} 生成的 state 还原 clientId、clientSecret、redirectUri 后换取令牌，
     * state 为空或拆不出三段时三者传 null。回调由授权服务器经用户浏览器发起，没有存储源的代理配置，换取令牌不走网络出站代理。
     *
     * @param   code
     *          授权码
     * @param   state
     *          授权请求携带的 state
     * @return  令牌结果
     */
    default OAuth2TokenDTO getTokenByCallback(String code, String state) {
        Logger log = LoggerFactory.getLogger(getClass());
        if (log.isDebugEnabled()) {
            log.debug("授权回调参数信息: code: {}, state: {}", LogSanitizer.maskToken(code), LogSanitizer.maskToken(state));
        }

        String clientId = null;
        String clientSecret = null;
        String redirectUri = null;
        if (StringUtils.isNotEmpty(state)) {
            String[] stateArr = Base64.decodeStr(state).split("::");
            if (stateArr.length >= 3) {
                clientId = stateArr[0];
                clientSecret = stateArr[1];
                redirectUri = stateArr[2];
            }
        }
        return getTokenByCode(code, clientId, clientSecret, redirectUri, ProxyConfig.disabled());
    }

    /**
     * 发送授权码换取令牌请求并转换为令牌结果。令牌端点返回 4xx/5xx 或其他非 200 状态时返回携带原始响应体的失败结果，
     * 回调页的调试详情据此展示服务商返回的错误；成功响应中缺少的字段在结果中为 null。
     *
     * @param   clientId
     *          应用 clientId
     * @param   clientSecret
     *          应用 clientSecret
     * @param   redirectUri
     *          回调地址
     * @param   tokenRequest
     *          向令牌端点发送请求，端点返回 4xx/5xx 时抛出 {@link RestClientResponseException}
     * @return  令牌结果
     */
    default OAuth2TokenDTO exchangeToken(String clientId, String clientSecret, String redirectUri,
                                         Supplier<ResponseEntity<String>> tokenRequest) {
        ResponseEntity<String> response;
        try {
            response = tokenRequest.get();
        } catch (RestClientResponseException e) {
            LoggerFactory.getLogger(getClass()).warn("授权码换取令牌失败, status: {}", e.getStatusCode().value());
            return OAuth2TokenDTO.fail(clientId, clientSecret, redirectUri, e.getResponseBodyAsString());
        }

        String responseBody = response.getBody();
        if (response.getStatusCode().value() != HttpStatus.OK.value()) {
            return OAuth2TokenDTO.fail(clientId, clientSecret, redirectUri, responseBody);
        }

        ObjectNode jsonBody = JsonUtil.parseObjectNodeRequired(responseBody);
        String accessToken = jsonBody.has(ACCESS_TOKEN_FIELD_NAME) ? jsonBody.get(ACCESS_TOKEN_FIELD_NAME).asText() : null;
        String refreshToken = jsonBody.has(REFRESH_TOKEN_FIELD_NAME) ? jsonBody.get(REFRESH_TOKEN_FIELD_NAME).asText() : null;
        Integer expiresIn = jsonBody.has(EXPIRES_IN_FIELD_NAME) ? jsonBody.get(EXPIRES_IN_FIELD_NAME).asInt() : null;
        Integer expiredAt = expiresIn == null ? null : expiresIn + (int) (System.currentTimeMillis() / 1000);
        return OAuth2TokenDTO.success(clientId, clientSecret, redirectUri, accessToken, refreshToken, responseBody, expiredAt);
    }

}