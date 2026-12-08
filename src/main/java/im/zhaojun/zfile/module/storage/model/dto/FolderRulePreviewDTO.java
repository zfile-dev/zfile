package im.zhaojun.zfile.module.storage.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 目录规则效果预览结果.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "目录规则效果预览结果")
public class FolderRulePreviewDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "当前目录, 相对预览用户根路径")
    private String path;

    @Schema(title = "预览用户在存储源中的根路径")
    private String rootPath;

    @Schema(title = "当前目录超过返回上限时为 true")
    private boolean truncated;

    @Schema(title = "预览用户拥有忽略该规则的权限时为 true, 此时规则不对其生效")
    private boolean exempt;

    @Schema(title = "当前目录本身的判断结果")
    private FolderRulePreviewItemDTO current;

    @Schema(title = "当前目录下的子目录")
    private List<FolderRulePreviewItemDTO> items = new ArrayList<>();

}