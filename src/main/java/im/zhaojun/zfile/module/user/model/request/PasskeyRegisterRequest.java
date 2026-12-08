package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 注册请求")
public class PasskeyRegisterRequest {

    @Schema(title = "Challenge", description = "注册时生成的 Challenge（Base64URL 编码）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Challenge 不能为空")
    private String challenge;

    @Schema(title = "凭证 JSON", description = "navigator.credentials.create() 返回的凭证 JSON 字符串", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "凭证数据不能为空")
    private String credentialJson;

    @Schema(title = "设备名称", description = "用户自定义的设备名称", example = "我的 MacBook")
    private String deviceName;

}