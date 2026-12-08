package im.zhaojun.zfile.module.storage.oauth2.service;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import jakarta.annotation.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * 百度网盘 OAuth2 授权码模式服务
 *
 * @author zhaojun
 */
@Component
public class BaiduNetdiskOAuth2ServiceImpl implements IOAuth2Service {

    @Resource
    private ZFileProperties zFileProperties;

    /**
     * 百度 OAuth2 授权页地址
     */
    public static final String BAIDU_AUTHORIZE_URL = "https://openapi.baidu.com/oauth/2.0/authorize";

    /**
     * 百度 OAuth2 token 接口地址(code 换令牌, 官方为 GET + query 传参)
     */
    public static final String BAIDU_OAUTH2_TOKEN_URL = "https://openapi.baidu.com/oauth/2.0/token";

    /**
     * 授权范围, 固定 basic,netdisk(缺 netdisk 时调用网盘接口报 errno -6)
     */
    public static final String BAIDU_OAUTH2_SCOPE = "basic,netdisk";

    /**
     * token 接口 HTTP 执行函数: 入参为完整请求 URL 与网络代理配置, 返回响应体(非 2xx 时返回 OAuth 错误体).
     * 默认真实请求百度, 可注入替换便于单元测试.
     */
    private BiFunction<String, ProxyConfig, String> tokenRequestExecutor = this::requestTokenEndpoint;

    /**
     * 生成百度网盘 OAuth2 授权地址，state 携带 Base64 编码的客户端参数供回调还原。
     *
     * @param   clientId
     *          应用 AppKey
     * @param   clientSecret
     *          应用 SecretKey
     * @param   redirectUri
     *          回调地址, 为空时回退配置默认值(oob)
     * @return  授权页完整地址
     */
    @Override
    public String generateAuthorizationUrl(String clientId, String clientSecret, String redirectUri) {
        // AppKey/SecretKey/回调地址为空时回退内置默认应用凭据(application-default.properties), 允许用户在表单中覆盖为自有应用
        if (StringUtils.isEmpty(clientId)) {
            clientId = zFileProperties.getBaiduNetdisk().getClientId();
        }
        if (StringUtils.isEmpty(clientSecret)) {
            clientSecret = zFileProperties.getBaiduNetdisk().getClientSecret();
        }
        if (StringUtils.isEmpty(redirectUri)) {
            redirectUri = zFileProperties.getBaiduNetdisk().getRedirectUri();
        }
        // 内置默认凭据也缺失时才拒绝, 避免跳到百度报难以理解的错误
        if (StringUtils.isEmpty(clientId) || StringUtils.isEmpty(clientSecret)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "百度网盘 AppKey 与 SecretKey 不能为空, 请先在表单中填写应用凭据");
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("response_type", "code");
        query.put("client_id", clientId);
        query.put("redirect_uri", redirectUri);
        query.put("scope", BAIDU_OAUTH2_SCOPE);
        query.put("state", IOAuth2Service.encodeState(clientId, clientSecret, redirectUri));
        return RestClientSupport.appendQueryParams(BAIDU_AUTHORIZE_URL, query);
    }

    /**
     * 用授权码交换令牌；redirect_uri 必须与授权请求一致。
     *
     * @param   code
     *          授权码(有效期 10 分钟且仅一次有效)
     * @param   clientId
     *          应用 AppKey
     * @param   clientSecret
     *          应用 SecretKey
     * @param   redirectUri
     *          回调地址, 为空时回退配置默认值(oob)
     * @param   proxyConfig
     *          换取令牌请求使用的网络出站代理配置, 不使用代理时传 {@link ProxyConfig#disabled()}
     * @return  令牌结果, 失败时 body 为百度 OAuth 错误体({"error","error_description"})
     */
    @Override
    public OAuth2TokenDTO getTokenByCode(String code, String clientId, String clientSecret, String redirectUri,
                                         ProxyConfig proxyConfig) {
        // 未传应用凭据或回调地址时使用内置配置。
        if (StringUtils.isEmpty(clientId)) {
            clientId = zFileProperties.getBaiduNetdisk().getClientId();
        }
        if (StringUtils.isEmpty(clientSecret)) {
            clientSecret = zFileProperties.getBaiduNetdisk().getClientSecret();
        }
        if (StringUtils.isEmpty(redirectUri)) {
            redirectUri = zFileProperties.getBaiduNetdisk().getRedirectUri();
        }

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("grant_type", "authorization_code");
        query.put("code", code);
        query.put("client_id", clientId);
        query.put("client_secret", clientSecret);
        query.put("redirect_uri", redirectUri);
        String requestUrl = RestClientSupport.appendQueryParams(BAIDU_OAUTH2_TOKEN_URL, query);

        String responseBody = tokenRequestExecutor.apply(requestUrl, proxyConfig);

        ObjectNode jsonBody;
        try {
            jsonBody = JsonUtil.parseObjectNode(responseBody);
        } catch (Exception e) {
            // 网关错误页等非 JSON 对象响应, 翻译为失败结果而非系统异常
            jsonBody = null;
        }
        if (jsonBody == null || !jsonBody.hasNonNull(ACCESS_TOKEN_FIELD_NAME)) {
            // 失败响应形态 {"error":"...","error_description":"..."}, 原样保留 body 由调用方摘要后提示
            return OAuth2TokenDTO.fail(clientId, clientSecret, redirectUri, responseBody);
        }

        String accessToken = jsonBody.get(ACCESS_TOKEN_FIELD_NAME).asText();
        String refreshToken = jsonBody.path(REFRESH_TOKEN_FIELD_NAME).asText(null);
        int expiresIn = jsonBody.path(EXPIRES_IN_FIELD_NAME).asInt(0);
        Integer expiredAt = expiresIn + (int) (System.currentTimeMillis() / 1000);
        return OAuth2TokenDTO.success(clientId, clientSecret, redirectUri, accessToken, refreshToken, responseBody, expiredAt);
    }

    /**
     * 请求百度 token 接口；HTTP 错误响应的正文仍交由调用方按 OAuth JSON 判定。
     *
     * @param   url
     *          含全部 query 参数的完整请求地址
     * @param   proxyConfig
     *          网络出站代理配置
     * @return  响应体
     */
    private String requestTokenEndpoint(String url, ProxyConfig proxyConfig) {
        try {
            return RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig)).getRestClient()
                    .get()
                    .uri(RestClientSupport.toUri(url))
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            return e.getResponseBodyAsString();
        }
    }

    /**
     * 注入 token 接口 HTTP 执行函数, 仅供单元测试替换真实请求.
     *
     * @param   tokenRequestExecutor
     *          HTTP 执行函数, 入参为完整请求 URL 与网络代理配置
     */
    void setTokenRequestExecutor(BiFunction<String, ProxyConfig, String> tokenRequestExecutor) {
        this.tokenRequestExecutor = tokenRequestExecutor;
    }

}