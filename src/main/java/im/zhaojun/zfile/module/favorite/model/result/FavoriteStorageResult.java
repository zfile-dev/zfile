package im.zhaojun.zfile.module.favorite.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "收藏存储源统计")
public class FavoriteStorageResult {

    @Schema(title = "存储源 key")
    private String key;

    @Schema(title = "存储源名称")
    private String name;

    @Schema(title = "收藏数量", description = "当前用户在该存储源的全部收藏数量，包含尚未清理的失效收藏")
    private Long count;

}