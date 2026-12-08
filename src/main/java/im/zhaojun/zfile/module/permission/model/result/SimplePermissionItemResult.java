package im.zhaojun.zfile.module.permission.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 简化权限项结果（不含风险级别信息）
 *
 * @author zhaojun
 */
@Data
@Schema(description = "简化权限项信息")
public class SimplePermissionItemResult {

    @Schema(description = "权限标识")
    private String value;

    @Schema(description = "权限名称")
    private String name;

    @Schema(description = "权限描述")
    private String tips;

    @Schema(description = "依赖的权限标识列表")
    private List<String> requires;

}