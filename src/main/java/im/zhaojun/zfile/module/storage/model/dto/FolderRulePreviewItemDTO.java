package im.zhaojun.zfile.module.storage.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 目录规则效果预览项.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "目录规则效果预览项")
public class FolderRulePreviewItemDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "名称, 根目录为 /")
    private String name;

    @Schema(title = "相对预览用户根路径的完整路径")
    private String visibleFullPath;

    @Schema(title = "命中的第一条规则在请求规则列表中的下标, 没有规则命中时为空")
    private Integer matchedRuleIndex;

}