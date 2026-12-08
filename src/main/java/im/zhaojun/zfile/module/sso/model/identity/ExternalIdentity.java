package im.zhaojun.zfile.module.sso.model.identity;

import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;

/**
 * 经过协议验证并归一化的外部身份。
 *
 * @param   ssoConfigId
 *          SSO 配置 ID
 * @param   provider
 *          服务商标识
 * @param   protocolType
 *          认证协议
 * @param   issuer
 *          OIDC 已验证 Issuer，OAuth2 可为空
 * @param   subject
 *          外部账号稳定唯一 ID
 * @param   externalUsername
 *          外部用户名，仅展示
 * @param   externalEmail
 *          外部邮箱，仅展示
 * @param   displayName
 *          外部显示名称
 * @param   avatar
 *          外部头像
 */
public record ExternalIdentity(
        Integer ssoConfigId,
        String provider,
        SsoProtocolType protocolType,
        String issuer,
        String subject,
        String externalUsername,
        String externalEmail,
        String displayName,
        String avatar
) {
}