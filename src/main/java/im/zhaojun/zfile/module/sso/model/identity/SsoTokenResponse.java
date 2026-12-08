package im.zhaojun.zfile.module.sso.model.identity;

/**
 * OAuth/OIDC Token 响应中的必要字段。
 *
 * @param   accessToken
 *          Access Token
 * @param   idToken
 *          OIDC ID Token
 */
public record SsoTokenResponse(String accessToken, String idToken) {
}