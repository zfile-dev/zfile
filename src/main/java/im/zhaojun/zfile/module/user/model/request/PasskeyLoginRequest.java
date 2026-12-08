package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 登录请求")
public class PasskeyLoginRequest {

    @Schema(title = "Challenge", description = "认证时生成的 Challenge（Base64URL 编码）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Challenge 不能为空")
    private String challenge;

    @Schema(title = "凭证 JSON", description = "navigator.credentials.get() 返回的凭证 JSON 字符串", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "凭证数据不能为空")
    private String credentialJson;

    @Schema(title = "会话有效期(分钟)", description = "0表示仅本次，-1表示永不过期，null表示使用系统默认值", example = "10080")
    private Integer sessionExpireMinutes;

}