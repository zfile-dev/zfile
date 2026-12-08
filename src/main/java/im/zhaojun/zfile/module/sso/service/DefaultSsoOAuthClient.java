package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.UrlUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Map;

/**
 * 默认 SSO OAuth2 HTTP 客户端。
 *
 * <p>管理员配置的 SSO 服务及其 Discovery 文档作为可信来源，支持访问内网端点。</p>
 *
 * @author zhaojun
 */
@Service
public class DefaultSsoOAuthClient implements SsoOAuthClient {

    /**
     * 请求 Access Token。
     *
     * @param   tokenUrl
     *          Token 端点
     * @param   tokenParams
     *          Token 请求参数
     * @return  Token 响应
     */
    @Override
    public ResponseEntity<String> requestToken(String tokenUrl, Map<String, String> tokenParams) {
        RestClientHandle restClientHandle = RestClientSupport.createHandle();
        return restClientHandle.getRestClient()
                .post()
                .uri(parseEndpoint(tokenUrl))
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(tokenParams))
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * 请求用户信息。
     *
     * @param   userInfoUrl
     *          用户信息端点
     * @param   accessToken
     *          Access Token
     * @return  用户信息响应
     */
    @Override
    public ResponseEntity<String> requestUserInfo(String userInfoUrl, String accessToken) {
        RestClientHandle restClientHandle = RestClientSupport.createHandle();
        return restClientHandle.getRestClient()
                .get()
                .uri(parseEndpoint(userInfoUrl))
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .toEntity(String.class);
    }

    /**
     * 请求公开 JSON 文档。
     *
     * @param   url
     *          文档地址
     * @return  文档响应
     */
    @Override
    public ResponseEntity<String> requestDocument(String url) {
        RestClientHandle restClientHandle = RestClientSupport.createHandle();
        return restClientHandle.getRestClient()
                .get()
                .uri(parseEndpoint(url))
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .retrieve()
                .toEntity(String.class);
    }

    private URI parseEndpoint(String url) {
        URI uri = UrlUtils.parseHttpUri(url);
        if (uri == null || uri.getUserInfo() != null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "SSO 端点地址格式无效，请使用 HTTP/HTTPS 地址并单独配置认证信息");
        }
        return uri;
    }

}