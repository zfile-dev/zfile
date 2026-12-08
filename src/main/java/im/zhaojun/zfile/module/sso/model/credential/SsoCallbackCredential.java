package im.zhaojun.zfile.module.sso.model.credential;

import im.zhaojun.zfile.module.sso.model.enums.SsoExchangeAction;

/**
 * SSO 回调中转凭证。
 *
 * @param   action
 *          中转页动作
 * @param   payload
 *          动作载荷
 */
public record SsoCallbackCredential(SsoExchangeAction action, Object payload) {
}