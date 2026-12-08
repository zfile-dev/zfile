package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "已保存存储源内容浏览结果")
public class StorageContentBrowseResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "当前用户可见路径", example = "/docs")
    private String visiblePath;

    @Schema(title = "当前存储源内路径", example = "/users/alice/docs")
    private String storagePath;

    @Schema(title = "结果是否已截断", example = "false")
    private boolean truncated;

    @Schema(title = "当前层资源列表")
    private List<StorageContentBrowseItemResult> items;

}