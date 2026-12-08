package im.zhaojun.zfile.module.favorite.model.request;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "添加文件收藏请求")
public class FavoriteAddRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "用户可见文件路径", requiredMode = Schema.RequiredMode.REQUIRED, example = "/docs/a.mp4")
    @NotBlank(message = "文件路径不能为空")
    private String fullPath;

    @Schema(title = "文件名", requiredMode = Schema.RequiredMode.REQUIRED, example = "a.mp4")
    @NotBlank(message = "文件名不能为空")
    private String fileName;

    @Schema(title = "文件类型", requiredMode = Schema.RequiredMode.REQUIRED, example = "FILE")
    @NotNull(message = "文件类型不能为空")
    private FileTypeEnum fileType;

}