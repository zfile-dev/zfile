package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.config.model.enums.RootViewModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "显示设置局部更新请求参数类")
public class PatchViewConfigRequest {

    @Schema(title = "首页视图模式", example = "mixed", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "rootViewMode 不能为空")
    private RootViewModeEnum rootViewMode;

}