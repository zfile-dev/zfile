package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * OAuth2 令牌本地交换请求.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "OAuth2 令牌交换请求类")
public class OAuth2ExchangeRequest {

    @NotBlank(message = "存储源类型不能为空")
    @Schema(title = "存储源类型", requiredMode = Schema.RequiredMode.REQUIRED, example = "onedrive")
    private String type;

    @NotBlank(message = "授权结果不能为空")
    @Schema(title = "授权后的完整回调地址，百度网盘传纯授权码", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "http://localhost:18998/onedrive/callback?code=xxx&state=yyy")
    private String callbackUrl;

    @NotBlank(message = "授权会话标识不能为空")
    @Schema(title = "管理端授权会话标识", requiredMode = Schema.RequiredMode.REQUIRED)
    private String state;

    @Schema(title = "网络代理 ID，可空则不使用代理")
    private Integer proxyId;

}