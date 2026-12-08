package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "已保存存储源内容浏览结果项")
public class StorageContentBrowseItemResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "名称", example = "manual.pdf")
    private String name;

    @Schema(title = "类型", example = "file")
    private FileTypeEnum type;

    @Schema(title = "用户可见完整路径", example = "/docs/manual.pdf")
    private String visibleFullPath;

    @Schema(title = "存储源内完整路径", example = "/users/alice/docs/manual.pdf")
    private String storageFullPath;

}