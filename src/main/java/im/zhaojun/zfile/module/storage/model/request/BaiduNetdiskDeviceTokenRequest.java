package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 百度网盘设备码授权 - 轮询换取令牌请求.
 *
 * @author zhaojun
 */
@Data
public class BaiduNetdiskDeviceTokenRequest {

    @Schema(title = "应用 AppKey", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "AppKey 不能为空")
    private String appKey;

    @Schema(title = "应用 SecretKey", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "SecretKey 不能为空")
    private String secretKey;

    @Schema(title = "设备码", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "设备码不能为空")
    private String deviceCode;

    @Schema(title = "网络出站代理 ID", description = "从代理池选择的网络出站代理 ID, 留空则不使用代理", example = "1")
    private Integer proxyId;

}