package im.zhaojun.zfile.module.sso.model.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * SSO 本地双因素认证请求。
 */
@Data
public class SsoSecondFactorRequest {

    @NotBlank(message = "双因素认证凭证不能为空")
    private String secondFactorToken;

    @NotBlank(message = "双因素验证码不能为空")
    private String code;

}