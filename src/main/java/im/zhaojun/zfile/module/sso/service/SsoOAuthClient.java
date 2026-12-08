package im.zhaojun.zfile.module.sso.service;

import org.springframework.http.ResponseEntity;

import java.util.Map;

/**
 * SSO OAuth2 远程调用客户端。
 *
 * <p>远端返回 4xx/5xx 时各方法抛出 {@link org.springframework.web.client.RestClientResponseException}，
 * 不返回响应对象；调用方需捕获该异常才能给出带状态码的提示。
 *
 * @author zhaojun
 */
public interface SsoOAuthClient {

    /**
     * 请求 Access Token。
     *
     * @param   tokenUrl
     *          Token 端点
     * @param   tokenParams
     *          Token 请求参数
     * @return  Token 响应
     */
    ResponseEntity<String> requestToken(String tokenUrl, Map<String, String> tokenParams);

    /**
     * 请求用户信息。
     *
     * @param   userInfoUrl
     *          用户信息端点
     * @param   accessToken
     *          Access Token
     * @return  用户信息响应
     */
    ResponseEntity<String> requestUserInfo(String userInfoUrl, String accessToken);

    /**
     * 请求公开 JSON 文档。
     *
     * @param   url
     *          文档地址
     * @return  文档响应
     */
    ResponseEntity<String> requestDocument(String url);

}