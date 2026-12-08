package im.zhaojun.zfile.module.share.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "更新分享是否忽略文件夹密码请求")
public class UpdateShareIgnoreFolderPasswordRequest {

    @NotNull(message = "是否忽略文件夹密码不能为空")
    @Schema(title = "是否忽略文件夹密码",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "true")
    private Boolean ignoreFolderPassword;

}