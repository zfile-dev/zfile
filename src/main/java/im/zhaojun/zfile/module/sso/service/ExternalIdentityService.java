package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;

/**
 * 外部身份认证服务。
 */
public interface ExternalIdentityService {

    /**
     * 返回支持的认证协议。
     *
     * @return  认证协议
     */
    SsoProtocolType protocolType();

    /**
     * 验证外部身份并归一化。
     *
     * @param   config
     *          SSO 配置
     * @param   transaction
     *          授权事务
     * @param   code
     *          授权码
     * @param   redirectUri
     *          回调地址
     * @return  经过验证的外部身份
     */
    default ExternalIdentity authenticate(SsoConfig config, SsoAuthorizationTransaction transaction,
                                          String code, String redirectUri) {
        return authenticateDebug(config, transaction, code, redirectUri).identity();
    }

    /**
     * 认证并返回管理员测试所需的身份快照，包含归一化身份和服务商原始响应。
     *
     * @param   config
     *          SSO 配置
     * @param   transaction
     *          授权事务
     * @param   code
     *          授权码
     * @param   redirectUri
     *          回调地址
     * @return  测试结果
     */
    SsoTestResult authenticateDebug(SsoConfig config, SsoAuthorizationTransaction transaction,
                                    String code, String redirectUri);

}