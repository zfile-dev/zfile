package im.zhaojun.zfile.module.sso.model.credential;

import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;

/**
 * SSO 测试登录一次性凭证载荷。
 */
public record SsoTestCredential(SsoTestResult result) {
}