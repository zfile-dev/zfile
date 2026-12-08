package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
@Schema(description = "登录验证状态响应")
public class LoginVerifyStateResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "是否需要图片验证码", example = "true")
    private Boolean requireImageCaptcha;

    @Schema(title = "是否需要双因素认证", example = "false")
    private Boolean requireTwoFactor;

    @Schema(title = "是否需要 Turnstile 校验", example = "false")
    private Boolean requireTurnstile;

    @Schema(title = "Turnstile Site Key")
    private String turnstileSiteKey;

    @Schema(title = "当前 IP 是否已被锁定", example = "false")
    private Boolean ipLocked;

    @Schema(title = "剩余锁定秒数", example = "120")
    private Long retryAfterSeconds;

}