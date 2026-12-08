package im.zhaojun.zfile.module.favorite.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "取消文件收藏请求")
public class FavoriteRemoveRequest {

    @Schema(title = "收藏 ID", requiredMode = Schema.RequiredMode.REQUIRED,
            description = "收藏列表或文件列表中的收藏记录 ID")
    @NotNull(message = "收藏 ID 不能为空")
    private Integer favoriteId;

}