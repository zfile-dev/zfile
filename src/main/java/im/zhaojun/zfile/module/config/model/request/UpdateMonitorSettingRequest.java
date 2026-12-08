package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "监控显示设置请求参数类")
public class UpdateMonitorSettingRequest {

    @Schema(title = "监控图平滑(EWMA)开关", example = "true")
    @NotNull
    private Boolean monitorEwmaEnabled;

}