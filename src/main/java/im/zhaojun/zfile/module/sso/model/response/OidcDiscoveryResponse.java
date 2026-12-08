package im.zhaojun.zfile.module.sso.model.response;

/**
 * OIDC Discovery 必要端点。
 *
 * @param   issuer
 *          Issuer
 * @param   authorizationEndpoint
 *          授权端点
 * @param   tokenEndpoint
 *          Token 端点
 * @param   userInfoEndpoint
 *          UserInfo 端点
 * @param   jwksUri
 *          JWK Set 地址
 */
public record OidcDiscoveryResponse(
        String issuer,
        String authorizationEndpoint,
        String tokenEndpoint,
        String userInfoEndpoint,
        String jwksUri
) {
}