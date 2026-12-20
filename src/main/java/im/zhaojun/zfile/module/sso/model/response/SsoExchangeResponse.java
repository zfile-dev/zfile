package im.zhaojun.zfile.module.sso.model.response;

import im.zhaojun.zfile.module.sso.model.enums.SsoExchangeAction;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import lombok.Data;

/**
 * SSO 一次性中转码兑换结果。
 */
@Data
public class SsoExchangeResponse {

    private SsoExchangeAction action;

    private LoginResult loginResult;

    private String bindingToken;

    private String secondFactorToken;

    private Boolean passwordEnabled;

    private Boolean passkeyEnabled;

    private ProviderSummary provider;

    private ExternalAccountSummary externalAccount;

    /**
     * SSO 服务商最小展示信息。
     *
     * @param   id
     *          配置 ID
     * @param   provider
     *          服务商标识
     * @param   name
     *          显示名称
     * @param   icon
     *          图标
     */
    public record ProviderSummary(Integer id, String provider, String name, String icon) {
    }

    /**
     * 外部账号最小展示信息。
     *
     * @param   displayName
     *          显示名称
     * @param   username
     *          外部用户名
     * @param   maskedEmail
     *          脱敏邮箱
     */
    public record ExternalAccountSummary(String displayName, String username, String maskedEmail) {
    }

}