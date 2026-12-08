package im.zhaojun.zfile.module.sso.model.request;

import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 首次 SSO 登录绑定已有账号请求。
 */
@Data
public class SsoBindingConfirmRequest {

    @NotBlank(message = "绑定凭证不能为空")
    private String bindingToken;

    @Valid
    @NotNull(message = "本地账号认证信息不能为空")
    private UserLoginRequest loginRequest;

}