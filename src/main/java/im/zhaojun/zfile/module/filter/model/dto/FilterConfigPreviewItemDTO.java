package im.zhaojun.zfile.module.filter.model.dto;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 过滤规则效果预览项.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "过滤规则效果预览项")
public class FilterConfigPreviewItemDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "名称")
    private String name;

    @Schema(title = "类型")
    private FileTypeEnum type;

    @Schema(title = "相对预览用户根路径的完整路径")
    private String visibleFullPath;

    @Schema(title = "是否在列表和搜索中隐藏")
    private boolean hidden;

    @Schema(title = "目录是否禁止打开")
    private boolean accessDenied;

    @Schema(title = "文件是否禁止下载")
    private boolean downloadDenied;

    @Schema(title = "路径本身命中的规则下标")
    private List<Integer> matchedRuleIndexes = new ArrayList<>();

    @Schema(title = "通过直接上级目录命中的禁止下载规则下标")
    private List<Integer> parentDownloadRuleIndexes = new ArrayList<>();

}