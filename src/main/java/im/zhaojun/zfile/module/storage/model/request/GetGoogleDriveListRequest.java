package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * @author zhaojun
 */
@Data
@Schema(title="gd drive 列表请求类")
public class GetGoogleDriveListRequest {

    @NotBlank(message = "accessToken 不能为空")
    @Schema(title = "accessToken", requiredMode = Schema.RequiredMode.REQUIRED, example = "YOUR_ACCESS_TOKEN")
    private String accessToken;

    @Schema(title = "网络出站代理 ID", description = "从代理池选择的网络出站代理 ID, 留空则不使用代理", example = "1")
    private Integer proxyId;

}