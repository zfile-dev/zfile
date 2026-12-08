package im.zhaojun.zfile.module.sso.model.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 首次 SSO 登录使用 Passkey 绑定已有账号的认证开始请求。
 */
@Data
public class SsoPasskeyBindingStartRequest {

    @NotBlank(message = "绑定凭证不能为空")
    private String bindingToken;

}