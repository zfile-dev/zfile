package im.zhaojun.zfile.module.sso.model.request;

import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 首次 SSO 登录使用 Passkey 绑定已有账号的确认请求。
 */
@Data
public class SsoPasskeyBindingConfirmRequest {

    @NotBlank(message = "绑定凭证不能为空")
    private String bindingToken;

    @Valid
    @NotNull(message = "Passkey 认证信息不能为空")
    private PasskeyLoginRequest passkeyRequest;

}