package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * 用户登录请求参数
 *
 * @author zhaojun
 */
@Data
@Schema(description = "本地登录验证参数")
public abstract class LoginVerificationRequest {

    @Schema(title = "用户名", requiredMode = Schema.RequiredMode.REQUIRED, example = "admin")
    @NotBlank(message = "登录账号不能为空")
    private String username;

    @Schema(title = "图形验证码", example = "a1b2")
    private String captchaCode;

    @Schema(title = "图形验证码 UUID", example = "c140a792-4ca2-4dac-8d4c-35750b78524f")
    private String captchaUUID;

    @Schema(title = "双因素验证码", example = "123456")
    private String twoFactorCode;

    @Schema(title = "Turnstile 校验 Token")
    private String turnstileToken;

    @Schema(title = "会话有效期(分钟)", description = "0表示仅本次，-1表示永不过期，null表示使用系统默认值", example = "10080")
    private Integer sessionExpireMinutes;

}