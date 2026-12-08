package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 存储源临时路径浏览结果项.
 *
 * <p>仅包含路径选择所需的最小字段, 不含下载直链等敏感/无关字段, 避免临时浏览时生成或暴露直链.</p>
 *
 * @author zhaojun
 */
@Data
@Schema(description = "存储源临时路径浏览结果项")
public class StoragePathItemResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "名称", example = "documents")
    private String name;

    @Schema(title = "所在路径", example = "/")
    private String path;

    @Schema(title = "完整路径", example = "/documents")
    private String fullPath;

    @Schema(title = "类型", example = "folder")
    private FileTypeEnum type;

    /**
     * 只保留目录并裁剪为路径项，文件项丢弃，下载直链等字段不复制。
     *
     * @param   items
     *          目录浏览结果
     *
     * @return  目录对应的路径项，保持原顺序
     */
    public static List<StoragePathItemResult> foldersOf(List<FileItemResult> items) {
        List<StoragePathItemResult> result = new ArrayList<>();
        for (FileItemResult item : items) {
            if (item.getType() == FileTypeEnum.FOLDER) {
                StoragePathItemResult pathItem = new StoragePathItemResult();
                pathItem.setName(item.getName());
                pathItem.setPath(item.getPath());
                pathItem.setFullPath(item.getFullPath());
                pathItem.setType(item.getType());
                result.add(pathItem);
            }
        }
        return result;
    }

}