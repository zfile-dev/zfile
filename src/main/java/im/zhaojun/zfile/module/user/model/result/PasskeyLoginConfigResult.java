package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 登录配置")
public class PasskeyLoginConfigResult {

    @Schema(title = "是否启用 Passkey 登录", example = "true")
    private Boolean enable;

    @Schema(title = "登录页是否自动启用 Passkey", description = "仅对支持 Conditional UI 的浏览器生效", example = "false")
    private Boolean autoLogin;

}