package im.zhaojun.zfile.module.permission.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 简化权限分组结果（不含风险级别信息）
 *
 * @author zhaojun
 */
@Data
@Schema(description = "简化权限分组信息")
public class SimplePermissionGroupResult {

    @Schema(description = "分组标识", example = "FILE_WRITE")
    private String category;

    @Schema(description = "分组标签", example = "文件管理")
    private String label;

    @Schema(description = "排序序号")
    private int order;

    @Schema(description = "分组下的权限列表")
    private List<SimplePermissionItemResult> permissions;

}