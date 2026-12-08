package im.zhaojun.zfile.module.sso.model.credential;

/**
 * SSO 登录凭证载荷。
 *
 * @param   userId
 *          用户 ID
 * @param   ssoConfigId
 *          SSO 配置 ID
 * @param   bindingId
 *          绑定 ID
 */
public record SsoLoginCredential(Integer userId, Integer ssoConfigId, Integer bindingId) {
}