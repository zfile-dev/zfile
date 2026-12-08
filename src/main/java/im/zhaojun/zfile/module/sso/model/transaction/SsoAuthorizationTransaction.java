package im.zhaojun.zfile.module.sso.model.transaction;

import im.zhaojun.zfile.module.sso.model.enums.SsoAuthorizationIntent;

import java.time.Instant;

/**
 * 短期 SSO 授权事务。
 *
 * @param   state
 *          OAuth state
 * @param   ssoConfigId
 *          SSO 配置 ID
 * @param   provider
 *          服务商标识
 * @param   intent
 *          授权意图
 * @param   targetUserId
 *          主动绑定目标用户 ID
 * @param   codeVerifier
 *          PKCE verifier
 * @param   nonce
 *          OIDC nonce
 * @param   expiresAt
 *          过期时间
 */
public record SsoAuthorizationTransaction(
        String state,
        Integer ssoConfigId,
        String provider,
        SsoAuthorizationIntent intent,
        Integer targetUserId,
        String codeVerifier,
        String nonce,
        Instant expiresAt
) {
}