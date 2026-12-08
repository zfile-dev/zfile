package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "文件收藏设置请求参数类")
public class UpdateFavoriteSettingRequest {

    @Schema(title = "文件收藏功能开关", example = "true")
    @NotNull
    private Boolean favoriteEnabled;

}