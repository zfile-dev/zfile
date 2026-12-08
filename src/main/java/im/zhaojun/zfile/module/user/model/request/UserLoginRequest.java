package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import jakarta.validation.constraints.NotBlank;

/**
 * 用户登录请求参数
 *
 * @author zhaojun
 */
@Getter
@Setter
@Schema(description = "用户登录请求参数类")
public class UserLoginRequest extends LoginVerificationRequest {

    @Schema(title = "密码", requiredMode = Schema.RequiredMode.REQUIRED, example = "123456")
    @NotBlank(message = "密码不能为空")
    private String password;

}